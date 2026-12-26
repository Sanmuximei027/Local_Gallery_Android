package com.example.localgallery

import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HeartVectorCacheTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "heart-test-${UUID.randomUUID()}.db"
    private val file get() = File(context.noBackupFilesDir, name)
    private val wd = TrialModel.WD
    private val dino = TrialModel.DINO

    @After fun removeFixture() {
        if (file.exists()) assertTrue(SQLiteDatabase.deleteDatabase(file))
    }

    @Test fun remembersModelIndependentlyOfPausedTask() {
        val prefsName = "heart-selection-${UUID.randomUUID()}"
        fun isolated() = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences(prefsName, mode)
        }
        try {
            assertEquals(wd, HeartBackground.lastModel(isolated()))
            HeartBackground.saveSelection(isolated(), dino)
            assertEquals(dino, HeartBackground.lastModel(isolated()))
            val prefs = context.getSharedPreferences(prefsName, 0)
            prefs.edit().putString("paused", "old").commit()
            HeartBackground.saveSelection(isolated(), wd)
            assertTrue(!prefs.contains("paused"))
            assertEquals(wd, HeartBackground.lastModel(isolated()))
        } finally {
            context.deleteSharedPreferences(prefsName)
        }
    }

    @Test fun resumesAcrossChunksAndInvalidatesOnlyAffectedRows() {
        val stamps = (350L downTo 1L).associateWith { "v1" }
        val wdVector = FloatArray(768).apply { this[0] = .6f; this[lastIndex] = -.8f }
        val dinoVector = FloatArray(1152).apply { this[lastIndex] = -1f }
        HeartVectorCache(context, name).use { cache ->
            for (id in stamps.keys) cache.put(wd, id, "v1", wdVector)
            cache.put(dino, 1, "v1", dinoVector)
        }

        HeartVectorCache(context, name).use { cache ->
            val seen = mutableListOf<Long>()
            cache.read(wd, stamps + (129L to "edited") + (351L to "new")) { id, vector ->
                assertArrayEquals(wdVector, vector, 0f)
                seen.add(id)
            }
            assertEquals((1L..350L).filterNot { it == 129L }, seen)
            cache.put(wd, 1, "v2", wdVector)
            cache.prune(setOf(1L, 300L, 350L))
        }

        HeartVectorCache(context, name).use { cache ->
            fun hits(model: TrialModel, current: Map<Long, String>) = buildList<Long> {
                cache.read(model, current) { id, vector ->
                    assertArrayEquals(if (model == wd) wdVector else dinoVector, vector, 0f)
                    add(id)
                }
            }
            assertEquals(listOf(300L, 350L), hits(wd, stamps))
            assertEquals(listOf(1L), hits(wd, mapOf(1L to "v2")))
            assertEquals(listOf(1L), hits(dino, stamps))
        }
    }

    @Test fun bulkChangesRejectSingleEditsAndDifferentFileMetadata() {
        val original = (1L..100L).associateWith { "20:30:40:$it" }
        val vector = FloatArray(768).apply { this[0] = 1f }
        HeartVectorCache(context, name).use { cache ->
            for ((id, stamp) in original) cache.put(wd, id, stamp, vector)
        }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("UPDATE vectors SET vector = zeroblob(3072) WHERE media_id = 6")
        }
        HeartVectorCache(context, name).use { cache ->
            val refreshed = original.mapValues { "20:30:40:900" }
            assertTrue(cache.batchChanges(wd, refreshed.filterKeys { it <= 31L }).isEmpty())
            assertTrue(cache.batchChanges(wd, original + refreshed.filterKeys { it <= 89L }).isEmpty())
            assertTrue(cache.batchChanges(wd, original.mapValues { "20:30:40:${it.key + 500}" }).isEmpty())
            val mixed = refreshed + mapOf(
                1L to "21:30:40:900", 2L to "20:31:40:900", 3L to "20:30:41:900",
                4L to "20:30:40:901", 5L to "invalid", 101L to "20:30:40:900"
            )
            val changes = cache.batchChanges(wd, mixed)
            val hits = mutableSetOf<Long>()
            cache.read(wd, mixed, changes) { id, v ->
                assertArrayEquals(vector, v, 0f)
                hits.add(id)
            }
            assertEquals((7L..100L).toSet(), hits)
            cache.confirmChanges(wd, mixed, changes, hits)
            val confirmed = mutableSetOf<Long>()
            cache.read(wd, mixed) { id, _ -> confirmed.add(id) }
            assertEquals(hits, confirmed)
        }
    }

    @Test fun ignoresDamagedVectorsAndObsoleteModels() {
        HeartVectorCache(context, name).use { cache ->
            val vector = FloatArray(768).apply { this[0] = 1f }
            for (id in 1L..5L) cache.put(wd, id, "v1", vector)
        }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("UPDATE vectors SET vector = zeroblob(3) WHERE media_id = 1")
            db.execSQL("UPDATE vectors SET vector = zeroblob(3072) WHERE media_id = 2")
            val nan = ByteBuffer.allocate(3072).order(ByteOrder.LITTLE_ENDIAN).putFloat(Float.NaN)
            db.execSQL("UPDATE vectors SET vector = ? WHERE media_id = 3", arrayOf(nan.array()))
            db.execSQL("UPDATE vectors SET model = 'old' WHERE media_id = 4")
        }
        HeartVectorCache(context, name).use { cache ->
            val seen = mutableListOf<Long>()
            cache.read(wd, (1L..5L).associateWith { "v1" }) { id, _ -> seen.add(id) }
            assertEquals(listOf(5L), seen)
        }
    }
}
