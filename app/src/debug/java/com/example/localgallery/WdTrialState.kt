package com.example.localgallery

import android.app.Application
import android.content.ContentResolver
import android.provider.MediaStore.Images.Media
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.DataInputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class WdProgress(val stage: String, val done: Int = 0, val total: Int = 0)

internal data class WdResults(
    val items: Map<String, MediaItem>,
    val sample: WdSample,
    val wd: Map<String, WdFeature?>,
    val mobile: Map<String, WdFeature?>,
    val dino: Map<String, WdFeature?>,
    val includeWd: Boolean = true
) {
    fun common(id: String) = dino[id] != null && mobile[id] != null && (!includeWd || wd[id] != null)

    fun ranked(
        seed: String,
        candidates: List<String>,
        model: TrialModel,
        mode: DinoMode = DinoMode.COMBINED
    ): List<String> {
        if (!common(seed) || (model == TrialModel.WD && !includeWd)) return emptyList()
        fun vector(id: String) = when (model) {
            TrialModel.DINO -> dinoVector(checkNotNull(dino[id]), mode)
            TrialModel.MOBILE -> checkNotNull(mobile[id]).vector
            TrialModel.WD -> checkNotNull(wd[id]).vector
        }
        return wdTopTen(vector(seed), candidates.filter(::common).associateWith(::vector))
    }
}

// The gallery already separates GIFs. WebP's VP8X flags and PNG's acTL chunk
// distinguish the other common animated files before any model sees them.
internal fun ContentResolver.staticImage(item: MediaItem): Boolean {
    if (item.mimeType != "image/webp" && item.mimeType != "image/png") return true
    return try {
        DataInputStream(openInputStream(item.contentUri)?.buffered() ?: return false).use { input ->
            if (item.mimeType == "image/webp") {
                input.skipBytes(12)
                if (input.readInt() != 0x56503858) return true // VP8X
                input.skipBytes(4)
                return input.readUnsignedByte() and 2 == 0
            }
            input.skipBytes(8)
            while (true) {
                val size = input.readInt()
                when (input.readInt()) {
                    0x6163544c -> return false // acTL
                    0x49444154 -> return true  // IDAT
                }
                if (size !in 0..16_777_216 || input.skipBytes(size + 4) != size + 4) break
            }
            false
        }
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

// The gallery snapshot can outlive a change in Android's selected-photos permission.
// Check only IDs from the existing heart source, stopping as soon as the sample is full.
private suspend fun ContentResolver.readable(
    order: List<String>, items: Map<String, MediaItem>, limit: Int, initial: Boolean
): List<String> {
    val result = ArrayList<String>()
    for (chunk in order.asSequence().filter { it in items }.chunked(limit)) {
        currentCoroutineContext().ensureActive()
        val ids = chunk.map { items.getValue(it).id.toString() }.toTypedArray()
        val visible = HashSet<Long>()
        query(Media.EXTERNAL_CONTENT_URI, arrayOf(Media._ID),
            "${Media._ID} IN (${ids.joinToString { "?" }}) AND ${Media.SIZE} > 0",
            ids, null)?.use { cursor ->
            while (cursor.moveToNext()) visible.add(cursor.getLong(0))
        }
        for (key in chunk) {
            currentCoroutineContext().ensureActive()
            val item = items.getValue(key)
            if (item.id in visible && (!initial || staticImage(item))) result.add(key)
            if (result.size == limit) return result
        }
    }
    return result
}

internal class WdTrialState(application: Application) : AndroidViewModel(application) {
    private val engine = WdTrialEngine(application)
    private val resolver = application.contentResolver
    private var sample: WdSample? = null
    // Never expose a partially processed expansion when a user cancels and reopens the trial.
    private var completedIds = emptySet<String>()
    private var job: Job? = null
    var results by mutableStateOf<WdResults?>(null)
        private set
    var progress by mutableStateOf<WdProgress?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var report by mutableStateOf<WdReport?>(null)
        private set
    var wdReport by mutableStateOf<WdReport?>(null)
        private set
    var completedLimit by mutableStateOf(0)
        private set
    var selection by mutableStateOf<String?>(null)
    var model by mutableStateOf(TrialModel.DINO)
    var dinoMode by mutableStateOf(DinoMode.COMBINED)

    fun cancel() {
        job?.cancel()
    }

    fun leave() {
        cancel()
        results = null
    }

    private fun clearSample() {
        sample = null
        results = null
        completedLimit = 0
        completedIds = emptySet()
        report = null
        wdReport = null
        model = TrialModel.DINO
    }

    fun restart(eligible: List<MediaItem>, favorites: Set<String>) {
        clearSample()
        update(eligible, favorites, 30)
    }

    // Re-entry checks metadata only. Only a button press passes a non-zero limit.
    fun update(eligible: List<MediaItem>, favorites: Set<String>, limit: Int = 0, addWd: Boolean = false) {
        if (limit == 0 && sample == null && job?.isCompleted != false) return
        val previous = job
        if (limit != 0 && previous?.isCompleted == false) return
        previous?.cancel()
        progress = WdProgress("核对可访问的图片")
        problem = null
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                previous?.join()
                val existing = sample
                if (existing == null && limit == 0) return@launch
                val (plan, items) = withContext(Dispatchers.IO) {
                    val pool = eligible.asSequence().filter { it.mediaType == MediaType.IMAGE }
                        .associateBy { it.contentUri.toString() }
                    val order = existing ?: wdSample(pool.keys, favorites, Int.MAX_VALUE, Int.MAX_VALUE)
                    val seeds = resolver.readable(order.seeds, pool, 10, existing == null)
                    val candidates = if (seeds.isEmpty()) emptyList()
                        else resolver.readable(order.candidates, pool, 300, existing == null)
                    WdSample(seeds, candidates) to (seeds + candidates).associateWith(pool::getValue)
                }
                engine.wd.keys.retainAll(items.keys)
                engine.mobile.keys.retainAll(items.keys)
                engine.dino.keys.retainAll(items.keys)
                if (plan.seeds.isEmpty() || plan.candidates.isEmpty()) {
                    clearSample()
                    problem = if (plan.seeds.isEmpty()) "允许的来源里没有可读取的红心静态图，请检查权限或先点红心。"
                        else "允许的来源里没有可读取的未收藏静态图。"
                    return@launch
                }
                sample = plan
                fun publish() {
                    results = WdResults(items, plan,
                        engine.wd.filterKeys { it in completedIds },
                        engine.mobile.filterKeys { it in completedIds },
                        engine.dino.filterKeys { it in completedIds },
                        includeWd = wdReport != null)
                }
                publish()
                if (limit == 0) return@launch
                // Adding WD never pulls in replacement candidates if favorites changed.
                val seeds = plan.seeds.filter { it in favorites && (!addWd || it in completedIds) }
                val candidates = plan.candidates.filter { it !in favorites && (!addWd || it in completedIds) }.take(limit)
                if (seeds.isEmpty() || candidates.isEmpty()) {
                    clearSample()
                    problem = "本批已没有可用的红心或未收藏候选，请重新开始。"
                    return@launch
                }
                val ids = seeds + candidates
                val models = if (addWd) setOf(TrialModel.WD) else setOf(TrialModel.DINO, TrialModel.MOBILE)
                val measured = engine.run(ids.map(items::getValue), models) { stage, done, total ->
                    progress = WdProgress(stage, done, total)
                }
                if (addWd) {
                    wdReport = measured
                    model = TrialModel.WD
                } else {
                    completedIds = ids.toSet()
                    completedLimit = limit
                    report = measured
                    wdReport = null
                    if (model == TrialModel.WD) model = TrialModel.DINO
                }
                publish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: WdProblem) {
                problem = e.message
            } catch (_: SecurityException) {
                results = null
                problem = "图片访问权限已变化，请重新授权后再试。"
            } catch (_: OutOfMemoryError) {
                problem = "内存不足，已停止试验。"
            } catch (_: LinkageError) {
                problem = "本机无法加载模型运行库，请检查系统和 CPU 架构。"
            } catch (_: Exception) {
                problem = "${progress?.stage.orEmpty()}失败，请检查读取权限、模型版本和可用内存。"
            } finally {
                if (job === currentCoroutineContext()[Job]) progress = null
            }
        }
        job?.start()
    }
}
