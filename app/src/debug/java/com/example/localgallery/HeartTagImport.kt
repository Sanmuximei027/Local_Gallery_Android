package com.example.localgallery

import android.content.Context
import android.util.Log
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// The gallery only reads labels already requested by the user. No model is
// opened and no photo is decoded when rebuilding the search index.
internal suspend fun loadAddedWdTags(context: Context, items: List<MediaItem>): Map<Long, List<String>> =
    withContext(Dispatchers.IO) {
        if (!File(context.noBackupFilesDir, "heart-vectors.db").isFile) return@withContext emptyMap()
        try {
            HeartVectorCache(context, readOnly = true).use { cache ->
                val saved = cache.savedWdTags()
                if (saved.isEmpty()) return@withContext emptyMap()
                val current = heartStamps(context, items.filter { it.mediaType == MediaType.IMAGE && it.id in saved })
                val changes = cache.batchChanges(TrialModel.WD, current)
                buildMap {
                    for ((id, entry) in saved) {
                        if (entry.first == current[id] || entry.first == changes[id]) put(id, entry.second)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("HeartTags", "Cannot load saved labels: ${e.javaClass.simpleName}")
            emptyMap()
        }
    }

// Called on IO under the scan lock. The result is committed once, after every
// batch succeeds. Never call a photo decoder or fall back to a full WD scan.
internal suspend fun addWdTags(
    context: Context, cache: HeartVectorCache, current: Map<Long, String>,
    progress: (Int) -> Unit = {}
): Int {
    val changes = cache.batchChanges(TrialModel.WD, current)
    val pending = cache.untaggedWdIds().filter(current::containsKey)
    if (pending.isEmpty()) return 0
    val job = currentCoroutineContext()
    val labels = mutableMapOf<Long, List<String>>()
    withCachedWdTagger(context) { tagger ->
        for (part in pending.asSequence().chunked(128)) {
            job.ensureActive()
            val batch = mutableListOf<Pair<Long, FloatArray>>()
            cache.read(TrialModel.WD, part.associateWith(current::getValue), changes) { id, vector ->
                batch.add(id to vector)
            }
            for (rows in batch.chunked(32)) {
                job.ensureActive()
                val predictions = tagger.predict(rows.map { it.second })
                check(predictions.size == rows.size)
                rows.forEachIndexed { i, (id, _) ->
                    labels[id] = predictions[i]
                }
                progress(labels.size)
            }
        }
    }
    job.ensureActive()
    cache.saveWdTags(current, changes, labels)
    return labels.values.count { it.isNotEmpty() }
}
