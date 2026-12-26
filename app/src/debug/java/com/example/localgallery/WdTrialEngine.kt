package com.example.localgallery

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock.elapsedRealtime
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class TrialModel { DINO, MOBILE, WD }

internal class WdFeature(
    val vector: FloatArray,
    val tags: List<String> = emptyList(),
    val style: FloatArray? = null
)

internal data class WdTiming(
    val loadMs: Long, val success: Int, val failed: Int, val medianMs: Long, val batchMs: Long
)
internal data class WdReport(
    val wd: WdTiming,
    val mobile: WdTiming,
    val dino: WdTiming,
    val elapsedMs: Long,
    val peakRssKiB: Long?
)

private fun processPeakKiB(): Long? = runCatching {
    File("/proc/self/status").useLines { lines ->
        lines.firstOrNull { it.startsWith("VmHWM:") }
            ?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()
    }
}.getOrNull()

internal class WdTrialEngine(context: Context) {
    private val app = context.applicationContext
    // A null entry is a completed, unsuccessful attempt. Do not retry on expansion or resume.
    val wd = mutableMapOf<String, WdFeature?>()
    val mobile = mutableMapOf<String, WdFeature?>()
    val dino = mutableMapOf<String, WdFeature?>()

    private fun checkMemory(reserveMiB: Long = 64L) {
        val info = ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        // Leave the system's low-memory reserve alone, including during native session creation.
        if (info.lowMemory || info.availMem - info.threshold < reserveMiB * 1024 * 1024)
            throw WdProblem("可用内存不足，已停止试验。请关闭其他应用后再试。")
    }

    suspend fun run(
        items: List<MediaItem>,
        models: Set<TrialModel> = TrialModel.entries.toSet(),
        onProgress: (String, Int, Int) -> Unit
    ): WdReport = withContext(Dispatchers.Default) {
        HeartBackground.lock.withLock {
            val started = elapsedRealtime()
            val batch = items.associateBy { it.contentUri.toString() }
            val pendingDino = batch.filterKeys { TrialModel.DINO in models && it !in dino }
            val pendingMobile = batch.filterKeys { TrialModel.MOBILE in models && it !in mobile }
            val pendingWd = batch.filterKeys { TrialModel.WD in models && it !in wd }
            val total = pendingDino.size + pendingMobile.size + pendingWd.size
            var done = 0
            val empty = WdTiming(0, 0, 0, 0, 0)

            suspend fun measure(
                stage: String,
                loadMs: Long,
                pending: Map<String, MediaItem>,
                cache: MutableMap<String, WdFeature?>,
                extract: suspend (MediaItem) -> WdFeature?
            ): WdTiming {
                val startBatch = elapsedRealtime()
                val times = ArrayList<Long>()
                onProgress(stage, done, total)
                for ((id, item) in pending) {
                    currentCoroutineContext().ensureActive()
                    val start = elapsedRealtime()
                    val feature = extract(item)
                    cache[id] = feature
                    if (feature != null) times.add(elapsedRealtime() - start)
                    onProgress(stage, ++done, total)
                    currentCoroutineContext().ensureActive()
                    if (done == 1 || done % 8 == 0) checkMemory()
                }
                times.sort()
                val n = times.size
                val median = if (n == 0) 0 else (times[(n - 1) / 2] + times[n / 2]) / 2
                return WdTiming(loadMs, n, pending.size - n, median, elapsedRealtime() - startBatch)
            }

            val dinoTime = if (pendingDino.isEmpty()) empty else {
                onProgress("校验 DINOv2 文件", done, total)
                var load = 0L
                withDinoModel(app, onVerified = {
                    checkMemory(256)
                    onProgress("加载 DINOv2", done, total)
                    load = elapsedRealtime()
                }) { model ->
                    measure("DINOv2", elapsedRealtime() - load, pendingDino, dino) { model.extract(app, it) }
                }
            }
            currentCoroutineContext().ensureActive()
            val mobileTime = if (pendingMobile.isEmpty()) empty else {
                onProgress("加载原模型", done, total)
                val load = elapsedRealtime()
                val embedder = createHeartEmbedder(app)
                try {
                    measure("原模型", elapsedRealtime() - load, pendingMobile, mobile) { item ->
                        embedSafely(app, embedder, item)?.floatEmbedding()
                            ?.takeIf(::isValidVector)?.let { WdFeature(it) }
                    }
                } finally {
                    embedder.close()
                }
            }
            currentCoroutineContext().ensureActive()
            val wdTime = if (pendingWd.isEmpty()) empty else {
                onProgress("校验 WD 文件", done, total)
                var load = 0L
                withWdModel(app, onVerified = {
                    checkMemory(650)
                    onProgress("加载 WD", done, total)
                    load = elapsedRealtime()
                }) { model ->
                    measure("WD", elapsedRealtime() - load, pendingWd, wd) { model.extract(app, it) }
                }
            }
            WdReport(wdTime, mobileTime, dinoTime, elapsedRealtime() - started, processPeakKiB())
        }
    }
}
