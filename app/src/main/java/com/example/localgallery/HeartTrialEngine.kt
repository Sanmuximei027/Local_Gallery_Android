package com.example.localgallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Size
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.Embedding
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class HeartTrialMatch(val item: MediaItem, val seed: MediaItem, val score: Double)

data class HeartTrialResult(
    val matches: List<HeartTrialMatch>,
    val scanned: Int,
    val failed: Int,
    val seedsUsed: Int
)

/** A cancellable, in-memory pilot. Images and embeddings never leave the device. */
suspend fun runHeartTrial(
    context: Context,
    seeds: List<MediaItem>,
    candidates: List<MediaItem>,
    onProgress: suspend (done: Int, total: Int) -> Unit
): HeartTrialResult = withContext(Dispatchers.Default) {
    val embedder = createHeartEmbedder(context)
    try {
        val seedVectors = seeds.mapNotNull { seed ->
            currentCoroutineContext().ensureActive()
            embedSafely(context, embedder, seed)?.let { seed to it }
        }
        if (seedVectors.isEmpty()) return@withContext HeartTrialResult(emptyList(), 0, 0, 0)

        val matches = ArrayList<HeartTrialMatch>(candidates.size)
        var failed = 0
        candidates.forEachIndexed { index, candidate ->
            currentCoroutineContext().ensureActive()
            val vector = embedSafely(context, embedder, candidate)
            if (vector == null) {
                failed++
            } else {
                val best = seedVectors.maxByOrNull { (_, seedVector) ->
                    ImageEmbedder.cosineSimilarity(vector, seedVector)
                }!!
                matches += HeartTrialMatch(
                    candidate, best.first, ImageEmbedder.cosineSimilarity(vector, best.second)
                )
            }
            val done = index + 1
            if (done % 8 == 0 || done == candidates.size) onProgress(done, candidates.size)
        }
        HeartTrialResult(matches.sortedByDescending { it.score }.take(30), candidates.size, failed, seedVectors.size)
    } finally {
        embedder.close()
    }
}

internal fun createHeartEmbedder(context: Context): ImageEmbedder {
    val options = ImageEmbedder.ImageEmbedderOptions.builder()
        .setBaseOptions(BaseOptions.builder().setModelAssetPath("mobilenet_v3_small.tflite").build())
        .build()
    return ImageEmbedder.createFromOptions(context.applicationContext, options)
}

internal fun embedSafely(context: Context, embedder: ImageEmbedder, item: MediaItem): Embedding? {
    val bitmap = try {
        readSmallBitmap(context, item)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        return null
    } ?: return null
    return try {
        BitmapImageBuilder(bitmap).build().use { image ->
            embedder.embed(image).embeddingResult().embeddings().firstOrNull()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } finally {
        bitmap.recycle()
    }
}

private fun readSmallBitmap(context: Context, item: MediaItem): Bitmap? {
    val resolver = context.contentResolver
    val uri = item.contentUri
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        return resolver.loadThumbnail(uri, Size(256, 256), null)
            .let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false).also { _ -> it.recycle() } }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
    val decode = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decode) }
}
