package com.example.localgallery

import android.content.ContentUris
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore.Images.Media
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class HeartPhaseTwoTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val database = "phase-two-${UUID.randomUUID()}.db"
    private val created = mutableListOf<Uri>()
    private val revisions = mutableMapOf<Long, String>()

    @After fun removeFixtures() {
        val removed = created.count { runCatching { resolver.delete(it, null, null) }.getOrNull() == 1 }
        val file = File(context.noBackupFilesDir, database)
        if (file.exists()) assertTrue(SQLiteDatabase.deleteDatabase(file))
        assertEquals(created.size, removed)
    }

    private fun fixture(index: Int): MediaItem {
        val name = "heart-${UUID.randomUUID()}.png"
        val uri = checkNotNull(resolver.insert(Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(Media.DISPLAY_NAME, name)
            put(Media.MIME_TYPE, "image/png")
            put(Media.RELATIVE_PATH, "Pictures")
            put(Media.IS_PENDING, 1)
        }))
        created.add(uri)
        val bitmap = DinoSamples.candidates[index].draw()
        try {
            checkNotNull(resolver.openOutputStream(uri)).use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
        val id = ContentUris.parseId(uri)
        revisions[id] = "original"
        return MediaItem(id, name, "", 0, 0, "image/png", MediaType.IMAGE)
    }

    // Each invocation reopens only this test's private cache. Reject any metadata
    // request outside the fixture scope, including unrelated pictures in other albums.
    private suspend fun run(
        scope: HeartScope,
        model: TrialModel = TrialModel.DINO,
        scan: Boolean = false,
        expectedFailures: Int = 0,
        observe: (HeartFeed) -> Unit = {}
    ): HeartFeed {
        var result: HeartFeed? = null
        HeartVectorCache(context, database).use { cache ->
            runHeartScan(context, cache, scope, model, scan, stamps = { items ->
                items.associate { item ->
                    check(item.id in scope.hearts || item.id in scope.candidates)
                    item.id to revisions.getValue(item.id)
                }
            }) { feed ->
                result = feed
                observe(feed)
            }
        }
        return checkNotNull(result).also {
            assertNull(it.error)
            assertFalse(it.running)
            assertEquals(expectedFailures, it.failed)
        }
    }

    @Test fun bulkGenerationPreviewAndResumeReuseBothModelsWithoutInference() = runBlocking {
        // Artificial IDs and stamps only. All selected-model rows must hit before any decoding.
        val items = (1L..80L).associateWith { MediaItem(it, "test", "", 0, 10, "image/png", MediaType.IMAGE) }
        val scope = HeartScope(items.filterKeys { it <= 10L }, items.filterKeys { it > 10L }, items.keys)
        val old = items.keys.associateWith { "10:20:30:$it" }
        val wd = FloatArray(768).apply { this[0] = 1f }
        val dino = FloatArray(1152).apply { this[0] = 1f }
        HeartVectorCache(context, database).use { cache ->
            for ((id, stamp) in old) {
                cache.put(TrialModel.DINO, id, stamp, dino)
                if (id <= 40L) cache.put(TrialModel.WD, id, stamp, wd)
                revisions[id] = "10:20:30:${101 + (id - 1) / 20}"
            }
        }
        val preview = run(scope)
        assertEquals(80, preview.reused)
        assertEquals(40, preview.otherCached)
        assertEquals(10, preview.readyHearts)
        assertEquals(70, preview.readyCandidates)
        fun exact(model: TrialModel, stamps: Map<Long, String>): Int {
            var count = 0
            HeartVectorCache(context, database).use { cache -> cache.read(model, stamps) { _, _ -> count++ } }
            return count
        }
        assertEquals(80, exact(TrialModel.DINO, old))
        assertEquals(0, exact(TrialModel.DINO, revisions))
        val resumed = run(scope, scan = true) { assertFalse(it.running) }
        assertEquals(80, resumed.reused)
        assertEquals(preview.photos, resumed.photos)
        assertEquals(80, exact(TrialModel.DINO, revisions))
        assertEquals(40, exact(TrialModel.WD, old))
        revisions[80L] = "10:20:30:105"
        assertEquals(79, run(scope).reused)
    }

    @Test fun damagedCandidateDoesNotBlockLaterImages() = runBlocking {
        assumeTrue(File(context.noBackupFilesDir, "dinov2-small/model.onnx").isFile)
        val images = List(4, ::fixture)
        val broken = images[2]
        val scope = HeartScope(images.take(1).associateBy { it.id }, images.drop(1).associateBy { it.id },
            images.mapTo(mutableSetOf()) { it.id })
        // Truncate a test-only PNG after a chunk header so the decoder sees invalid data.
        checkNotNull(resolver.openOutputStream(broken.contentUri, "wt")).use {
            it.write(byteArrayOf(-119,80,78,71,13,10,26,10,0,0,0,16,73,68,65,84))
        }
        val result = run(scope, scan = true, expectedFailures = 1)
        assertEquals(1, result.readyHearts)
        assertEquals(setOf(images[1].id, images[3].id), result.photos.map { it.id }.toSet())
        val retry = run(scope, scan = true, expectedFailures = 1)
        assertEquals(3, retry.reused)
        assertEquals(result.photos, retry.photos)
    }

    @Test fun recoverableImageErrorsAreIsolatedAndPauseStillWorks() = runBlocking {
        assertNull(readHeartImage { throw IllegalStateException("decoder") })
        assertNull(readHeartImage { throw WdProblem("invalid feature", invalidFeature = true) })
        val next = floatArrayOf(1f)
        assertTrue(next === readHeartImage { next })
        for (error in listOf(CancellationException(), SecurityException(), WdProblem("model"),
            android.database.sqlite.SQLiteFullException(), OutOfMemoryError())) {
            val thrown = runCatching { readHeartImage { throw error } }.exceptionOrNull()
            assertTrue(error === thrown)
        }
    }

    @Test fun wdVectorMatchesDualOutput() = runBlocking {
        assumeTrue(File(context.noBackupFilesDir, "wd-vit-v3/model.onnx").isFile)
        val item = fixture(0)
        withWdModel(context, {}) { session ->
            val dual = checkNotNull(session.extract(context, item))
            val embedding = checkNotNull(session.extract(context, item, includeTags = false))
            assertArrayEquals(dual.vector, embedding.vector, 0.000001f)
            assertTrue(embedding.tags.isEmpty())
        }
    }

    @Test fun dinoResumesAndUpdatesOnlyChanges() = runBlocking {
        assumeTrue(File(context.noBackupFilesDir, "dinov2-small/model.onnx").isFile)
        val items = List(17, ::fixture)
        val favorites = items.take(12).map { it.contentUri.toString() }.toSet()
        val albums = mapOf(
            "outside" to mapOf("a" to items.take(9) + items.last()),
            "one" to mapOf("b" to items.subList(9, 14)),
            "two" to mapOf("c" to items.subList(13, 16))
        )
        val selected = setOf("one", "two")
        val scope = heartScope(albums, favorites, selected)
        assertEquals(items.take(12).map { it.id }.toSet(), scope.hearts.keys)
        assertEquals(items.subList(12, 16).map { it.id }.toSet(), scope.candidates.keys)
        assertTrue(heartScope(albums, favorites, emptySet()).candidates.isEmpty())
        revisions.remove(items.last().id)
        val initial = run(scope)
        assertEquals(0, initial.readyHearts + initial.readyCandidates)
        assertTrue(initial.photos.isEmpty())

        val task = launch {
            run(scope, scan = true) {
                if (it.readyCandidates == 1) coroutineContext.cancel()
            }
        }
        task.join()
        assertTrue(task.isCancelled)
        val paused = run(scope)
        assertEquals(13, run(scope, TrialModel.WD).otherCached)
        assertEquals(12, paused.readyHearts)
        assertEquals(1, paused.readyCandidates)
        assertEquals(1, paused.photos.size)
        val resumed = run(scope, scan = true)
        assertEquals(13, resumed.reused)
        assertEquals(12, resumed.readyHearts)
        assertEquals(4, resumed.readyCandidates)
        assertEquals(scope.candidates.keys, resumed.photos.map { it.id }.toSet())
        val cached = run(scope, scan = true) { assertFalse(it.running) }
        assertEquals(16, cached.reused)
        assertEquals(resumed.photos, cached.photos)

        val changed = resumed.photos.first()
        revisions[changed.id] = "edited"
        val stale = run(scope)
        assertEquals(15, run(scope, TrialModel.WD).otherCached)
        assertEquals(15, stale.reused)
        assertFalse(changed in stale.photos)
        val updated = run(scope, scan = true)
        assertEquals(15, updated.reused)
        assertEquals(4, updated.readyCandidates)
        val liked = heartScope(albums, favorites + changed.contentUri.toString(), selected)
        val reranked = run(liked, scan = true) { assertFalse(it.running) }
        assertEquals(16, reranked.reused)
        assertEquals(13, reranked.readyHearts)
        assertEquals(3, reranked.photos.size)
        assertFalse(changed in reranked.photos)
    }

    @Test fun wdUsesAllHeartsAndSeparateCache() = runBlocking {
        assumeTrue(File(context.noBackupFilesDir, "wd-vit-v3/model.onnx").isFile)
        val items = List(3, ::fixture)
        val albums = mapOf("a" to mapOf("a" to items.take(1)), "b" to mapOf("b" to items.drop(1)))
        val scope = heartScope(albums, items.take(2).map { it.contentUri.toString() }.toSet(), setOf("b"))
        val wd = run(scope, TrialModel.WD, scan = true)
        assertEquals(2, wd.readyHearts)
        assertEquals(listOf(items.last()), wd.photos)
        assertEquals(3, run(scope, TrialModel.WD).reused)
        val comparison = run(scope, TrialModel.DINO)
        assertEquals(0, comparison.reused)
        assertEquals(3, comparison.otherCached)
        revisions[items.first().id] = "edited"
        assertEquals(2, run(scope, TrialModel.DINO).otherCached)
    }
}
