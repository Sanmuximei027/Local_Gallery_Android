package com.example.localgallery

import android.app.ActivityManager
import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.Build
import android.os.SystemClock.elapsedRealtime
import android.provider.MediaStore.Images.Media
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.sqrt

internal data class HeartFeed(
    val hearts: Int = 0,
    val candidates: Int = 0,
    val readyHearts: Int = 0,
    val readyCandidates: Int = 0,
    val failed: Int = 0,
    val reused: Int = 0,
    val running: Boolean = false,
    val checking: Boolean = false,
    val paused: Boolean = false,
    val stage: String = "",
    val error: String? = null,
    val photos: List<MediaItem> = emptyList(),
    val estimateSeconds: Long? = null,
    val otherCached: Int = 0
)

internal data class HeartScope(
    val hearts: Map<Long, MediaItem>,
    val candidates: Map<Long, MediaItem>,
    val visible: Set<Long>
)

internal typealias HeartAlbums = Map<String, Map<String, List<MediaItem>>>

internal fun heartScope(albums: HeartAlbums, favorites: Set<String>, selected: Set<String>): HeartScope {
    val hearts = linkedMapOf<Long, MediaItem>()
    val candidates = linkedMapOf<Long, MediaItem>()
    val visible = hashSetOf<Long>()
    for ((name, groups) in albums) {
        for (items in groups.values) for (item in items) {
            if (item.mediaType != MediaType.IMAGE) continue
            visible.add(item.id)
            if (item.contentUri.toString() in favorites) hearts[item.id] = item
            else if (name in selected) candidates[item.id] = item
        }
    }
    return HeartScope(hearts, candidates, visible)
}

// Recheck scoped IDs against MediaStore, even when the gallery snapshot is from disk.
// Comparing path and name in memory prevents using stale membership after a move.
internal suspend fun heartStamps(context: Context, items: Collection<MediaItem>): Map<Long, String> {
    val result = hashMapOf<Long, String>()
    val columns = mutableListOf(Media._ID, Media.DATA, Media.DISPLAY_NAME, Media.SIZE, Media.DATE_ADDED,
        Media.DATE_MODIFIED, Media.MIME_TYPE)
    if (Build.VERSION.SDK_INT >= 30) columns.add(Media.GENERATION_MODIFIED)
    for (part in items.asSequence().chunked(256)) {
        currentCoroutineContext().ensureActive()
        val byId = part.associateBy { it.id }
        val ids = byId.keys.map(Long::toString).toTypedArray()
        val where = "${Media._ID} IN (${ids.joinToString(",") { "?" }}) AND ${Media.SIZE} > 0"
        val rows = context.contentResolver.query(Media.EXTERNAL_CONTENT_URI, columns.toTypedArray(),
            where, ids, null) ?: throw WdProblem("无法核对相册，请稍后重试。")
        rows.use {
            while (it.moveToNext()) {
                val id = it.getLong(0)
                val item = byId[id] ?: continue
                if (it.getString(1).orEmpty() != item.path || it.getString(2) != item.name ||
                    it.getString(6).orEmpty() != item.mimeType) continue
                val gen = if (Build.VERSION.SDK_INT >= 30) it.getLong(7) else 0L
                result[id] = "${it.getLong(3)}:${it.getLong(4)}:${it.getLong(5)}:$gen"
            }
        }
    }
    return result
}

private fun Context.checkHeartResources(reserve: Int) {
    val info = ActivityManager.MemoryInfo()
    getSystemService(ActivityManager::class.java).getMemoryInfo(info)
    if (info.lowMemory || info.availMem - info.threshold < reserve * 1024L * 1024)
        throw WdProblem("内存不足，已暂停。请关闭其他应用后继续。")
    if (noBackupFilesDir.usableSpace < 96L * 1024 * 1024)
        throw WdProblem("手机存储空间不足，已暂停。请释放空间后继续。")
}

private fun unitVector(feature: WdFeature, model: TrialModel): FloatArray {
    val v = if (model == TrialModel.WD) feature.vector else dinoVector(feature, DinoMode.COMBINED)
    val length = sqrt(v.sumOf { it.toDouble() * it })
    require(length.isFinite() && length > 0)
    return FloatArray(v.size) { (v[it] / length).toFloat() }
}

// Only the work on one image is recoverable here. Cache writes, ranking, service
// state, and model initialization remain outside this boundary.
internal suspend fun readHeartImage(block: suspend () -> FloatArray?): FloatArray? = try {
    block()
} catch (e: Exception) {
    if (e is CancellationException || e is SecurityException || e is SQLiteException ||
        e is ai.onnxruntime.OrtException || e is WdProblem && !e.invalidFeature) throw e
    currentCoroutineContext().ensureActive()
    val site = e.stackTrace.firstOrNull { it.className.startsWith("com.example.localgallery.") }
    Log.w("HeartScan", "Skipped image: ${e.javaClass.simpleName} ${site?.fileName}:${site?.lineNumber}")
    null
}

// Called on a worker dispatcher. At most one native model is loaded. All temporary
// vectors except for the bounded taste profile are discarded as the cursor advances.
internal suspend fun runHeartScan(
    context: Context,
    cache: HeartVectorCache,
    scope: HeartScope,
    model: TrialModel,
    scan: Boolean,
    stamps: suspend (Collection<MediaItem>) -> Map<Long, String> = { heartStamps(context, it) },
    publish: (HeartFeed) -> Unit
) {
    val job = currentCoroutineContext()
    val heartKeys = stamps(scope.hearts.values)
    val candidateKeys = stamps(scope.candidates.values)
    val current = heartKeys + candidateKeys
    // Use the exact same validity checks for both counters. No second model is loaded.
    val other = if (model == TrialModel.WD) TrialModel.DINO else TrialModel.WD
    var otherCached = 0
    val otherChanges = cache.batchChanges(other, current)
    for (keys in listOf(heartKeys, candidateKeys)) {
        cache.read(other, keys, otherChanges) { _, _ ->
            job.ensureActive()
            otherCached++
        }
    }
    val changes = cache.batchChanges(model, current)
    val seen = hashSetOf<Long>()
    val matches = ArrayList<TasteMatch>()
    var taste = HeartTaste()
    var ready = 0
    var failed = 0
    var photos = emptyList<MediaItem>()
    fun buildTaste() {
        taste = HeartTaste()
        ready = 0
        cache.read(model, heartKeys, changes) { id, vector ->
            job.ensureActive()
            seen.add(id)
            taste.addHeart(vector)
            ready++
        }
    }
    fun rankCached() {
        cache.read(model, candidateKeys, changes) { id, vector ->
            job.ensureActive()
            seen.add(id)
            if (ready > 0) matches.add(taste.score(id, vector))
        }
    }
    buildTaste()
    val missingHearts = heartKeys.keys.filterNot(seen::contains).sorted()
    if (missingHearts.isEmpty() || !scan) rankCached()
    else cache.read(model, candidateKeys, changes) { id, _ -> job.ensureActive(); seen.add(id) }
    job.ensureActive()
    if (scan) cache.confirmChanges(model, current, changes, seen)
    val reused = seen.size
    val missingCandidates = candidateKeys.keys.filterNot(seen::contains).sortedDescending()
    val total = missingHearts.size + missingCandidates.size
    var start = 0L
    var processed = 0
    var lastSort = 0L
    fun report(stage: String, finished: Boolean = false) {
        val now = elapsedRealtime()
        if (matches.size != photos.size && (finished || photos.isEmpty() || now - lastSort > 6000)) {
            photos = rankedHearts(matches).map(scope.candidates::getValue)
            lastSort = now
        }
        val eta = if (processed > 0 && !finished) (now - start) * (total - processed) / processed / 1000 else null
        publish(HeartFeed(heartKeys.size, candidateKeys.size, ready, seen.size - ready, failed,
            reused, running = scan && !finished, stage = stage, photos = photos, estimateSeconds = eta,
            otherCached = otherCached,
            error = if (scan && finished && ready == 0 && heartKeys.isNotEmpty()) "红心均未能读取，无法推荐。" else null))
    }
    if (!scan || heartKeys.isEmpty() || candidateKeys.isEmpty() || total == 0) {
        report("", true)
        return
    }
    report(if (model == TrialModel.WD) "正在加载 WD" else "正在加载 DINOv2")
    suspend fun process(extract: suspend (MediaItem) -> WdFeature?) {
        start = elapsedRealtime()
        suspend fun fill(ids: List<Long>, hearts: Boolean) {
            val keys = if (hearts) heartKeys else candidateKeys
            val items = if (hearts) scope.hearts else scope.candidates
            for (chunk in ids.asSequence().chunked(8)) {
                job.ensureActive()
                context.checkHeartResources(64)
                // A long scan can span hours. Recheck membership and edits before each small batch.
                val fresh = stamps(chunk.map(items::getValue))
                for (id in chunk) {
                    job.ensureActive()
                    val item = items.getValue(id)
                    val stamp = keys.getValue(id)
                    val vector = readHeartImage {
                        if (fresh[id] != stamp || !context.contentResolver.staticImage(item)) null
                        else extract(item)?.let { unitVector(it, model) }
                    }
                    if (vector == null) failed++ else {
                        cache.put(model, id, stamp, vector)
                        seen.add(id)
                        if (hearts) ready++ else matches.add(taste.score(id, vector))
                    }
                    processed++
                    report(if (hearts) "分析全部红心" else "扫描所选相册")
                }
            }
        }
        if (missingHearts.isNotEmpty()) {
            fill(missingHearts, true)
            job.ensureActive()
            // Same stable heart order after pause, restart or moving a candidate to favorites.
            buildTaste()
            if (ready > 0) rankCached()
        }
        if (ready > 0) {
            report("扫描所选相册")
            fill(missingCandidates, false)
        }
    }
    when (model) {
        TrialModel.WD -> withWdModel(context, { context.checkHeartResources(650) }) { modelFile ->
            process { modelFile.extract(context, it, includeTags = false) }
        }
        TrialModel.DINO -> withDinoModel(context, { context.checkHeartResources(256) }) { modelFile ->
            process { modelFile.extract(context, it) }
        }
        TrialModel.MOBILE -> error("Unsupported heart model")
    }
    report("", true)
}
