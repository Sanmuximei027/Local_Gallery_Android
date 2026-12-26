package com.example.localgallery

import android.app.Instrumentation
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import android.os.SystemClock.elapsedRealtime
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WdCachedTaggerTest {
    private val test = InstrumentationRegistry.getInstrumentation()
    private val context = test.targetContext

    @Test fun normalizedWdVectorsMatchDualOutputInMixedBatches() = runBlocking {
        assumeTrue(File(context.noBackupFilesDir, "wd-vit-v3/model.onnx").isFile)
        // Synthetic references only. Never query MediaStore or the real vector cache.
        val original = withWdModel(context, {}) { wd ->
            DinoSamples.queries.take(3).map { sample ->
                val bitmap = sample.draw()
                val pixels = IntArray(448 * 448)
                try {
                    prepareWdPixels(bitmap, pixels)
                } finally {
                    bitmap.recycle()
                }
                wd.predict(pixels)
            }
        }
        val units = original.map { feature ->
            val v = feature.vector
            val length = sqrt(v.sumOf { it.toDouble() * it })
            FloatArray(v.size) { (v[it] / length).toFloat() }
        }
        val start = elapsedRealtime()
        val expectedTags = withCachedWdTagger(context) { tagger ->
            val ready = elapsedRealtime()
            val results = tagger.predict(units)
            assertEquals(original.size, results.size)
            assertTrue(results.any { it.isNotEmpty() })
            for ((i, actual) in results.withIndex()) {
                val expected = original[i].tags.mapNotNull(PhotoTagIndex::normalize).distinct()
                assertEquals(expected, actual.take(expected.size))
                assertTrue(actual.size <= 12)
                assertEquals(actual, actual.mapNotNull(PhotoTagIndex::normalize).distinct())
            }
            val mixed = tagger.predict(listOf(
                units[1], FloatArray(1152), FloatArray(768), FloatArray(768) { Float.NaN },
                FloatArray(768) { -units[1][it] }, units[0]
            ))
            assertEquals(results[1], mixed.first())
            assertTrue(mixed.subList(1, 5).all { it.isEmpty() })
            assertEquals(results[0], mixed.last())
            assertEquals(results[2], tagger.predict(listOf(units[2])).single())

            val batch = List(32) { units[it % units.size] }
            val batchStart = elapsedRealtime()
            val full = tagger.predict(batch)
            val duration = elapsedRealtime() - batchStart
            assertEquals(List(32) { results[it % results.size] }, full)
            test.sendStatus(2, Bundle().apply {
                putString(Instrumentation.REPORT_KEY_STREAMRESULT,
                    "\nCached WD: ${results.size} synthetic references matched, " +
                        "verify/load=${ready - start} ms, batch 32=$duration ms\n")
            })
            results
        }
        val name = "wd-label-test-${UUID.randomUUID()}.db"
        val file = File(context.noBackupFilesDir, name)
        try {
            val keys = (1L..6L).associateWith { "1:2:3:4" }
            HeartVectorCache(context, name).use { cache ->
                units.forEachIndexed { i, v -> cache.put(TrialModel.WD, i + 1L, "1:2:3:4", v) }
                cache.put(TrialModel.DINO, 4, "1:2:3:4", FloatArray(1152).apply { this[0] = 1f })
                cache.put(TrialModel.WD, 5, "1:2:3:5", units.first())
                cache.put(TrialModel.WD, 7, "1:2:3:4", units.first())
                assertTrue(cache.savedWdTags().isEmpty())
                assertEquals(expectedTags.count { it.isNotEmpty() }, addWdTags(context, cache, keys))
            }
            HeartVectorCache(context, name, readOnly = true).use { cache ->
                val saved = cache.savedWdTags()
                assertEquals(setOf(1L, 2L, 3L), saved.keys)
                expectedTags.forEachIndexed { i, words -> assertEquals(words, saved.getValue(i + 1L).second) }
            }
            HeartVectorCache(context, name).use { cache ->
                assertEquals(0, addWdTags(context, cache, keys.filterKeys { it <= 3L }))
                cache.put(TrialModel.WD, 1, "1:2:3:9", units.first())
                assertEquals(setOf(2L, 3L), cache.savedWdTags().keys)
            }
        } finally {
            if (file.isFile) assertTrue(SQLiteDatabase.deleteDatabase(file))
        }
    }
}
