package com.example.localgallery

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.Instrumentation
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore.Images.Media
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.FloatBuffer
import java.util.UUID
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class WdTrialInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val created = mutableListOf<Uri>()
    private val originalPair = setOf(TrialModel.WD, TrialModel.MOBILE)

    private fun record(summary: String) {
        Log.i("WdTrialTest", summary)
        InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply {
            putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\n$summary\n")
        })
    }

    private fun checkpoint(stage: String) {
        val rss = File("/proc/self/status").useLines { lines ->
            lines.firstOrNull { it.startsWith("VmRSS:") }?.substringAfter(':')?.trim()
        }
        val thermal = context.getSystemService(PowerManager::class.java).currentThermalStatus
        record("$stage RSS=$rss thermal=$thermal timeMs=${SystemClock.elapsedRealtime()}")
    }

    @Test fun transparentPixelsAndPaddingAreWhite() {
        val bitmap = Bitmap.createBitmap(448, 224, Bitmap.Config.ARGB_8888)
        try {
            bitmap.setPixel(0, 0, Color.RED)
            bitmap.setPixel(447, 223, Color.BLUE)
            val pixels = IntArray(448 * 448)
            prepareWdPixels(bitmap, pixels)
            assertEquals(Color.WHITE, pixels.first())
            assertEquals(Color.RED, pixels[112 * 448])
            assertEquals(Color.WHITE, pixels[224 * 448 + 224])
            assertEquals(Color.BLUE, pixels[336 * 448 - 1])
            assertEquals(Color.WHITE, pixels.last())
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun single() = trial { engine ->
        val item = fixture(0)
        checkpoint("baseline")
        val report = engine.run(listOf(item), originalPair) { stage, done, _ ->
            if (stage == "WD" || stage == "原模型") checkpoint("$stage $done")
        }
        record(report.toString())
        checkpoint("released")
        val id = item.contentUri.toString()
        val wd = checkNotNull(engine.wd[id])
        assertEquals(768, wd.vector.size)
        assertTrue(isValidVector(wd.vector) && wd.tags.size <= 5)
        record("WD dims=${wd.vector.size} suggestions=${wd.tags.size}")
        assertTrue(isValidVector(checkNotNull(engine.mobile[id]).vector))
    }

    // Check raw CPU output on the same generated pattern without logging individual scores.
    @Test fun rawOutputRange() = trial {
        val sample = fixture(0)
        val pixels = IntArray(448 * 448)
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, sample.contentUri)) { d, _, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            prepareWdPixels(bitmap, pixels)
        } finally {
            bitmap.recycle()
        }
        val bgr = FloatArray(pixels.size * 3) { i -> (pixels[i / 3] ushr (8 * (i % 3)) and 255).toFloat() }
        val env = OrtEnvironment.getEnvironment()
        val file = File(context.noBackupFilesDir, "wd-vit-v3/model.onnx")
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            env.createSession(file.absolutePath, options).use { session ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(bgr), longArrayOf(1,448,448,3)).use { input ->
                    session.run(mapOf("input" to input)).use { output ->
                        val scores = (output.get("output").get() as OnnxTensor).floatBuffer
                        val p = FloatArray(scores.remaining()).also { scores.get(it) }
                        record("WD raw count=${p.size} min=${p.minOrNull()} max=${p.maxOrNull()} nonFinite=${p.count { !it.isFinite() }}")
                        assertEquals(WD_TAG_COUNT, p.size)
                        assertTrue(p.all { it.isFinite() && it in -1e-6f..1.000001f })
                    }
                }
            }
        }
    }

    @Test fun batch() = trial { engine ->
        val items = MutableList(32) { fixture(it) }
        suspend fun verify(added: Int) {
            val previousWd = engine.wd.toMap()
            val previousMobile = engine.mobile.toMap()
            var progress = 0
            if (added > 0) checkpoint("baseline")
            val report = engine.run(items, originalPair) { stage, done, total ->
                if (stage == "WD" || stage == "原模型") {
                    assertEquals(added * 2, total)
                    progress = done
                    if (done == 0 || done == 1 || done % 30 == 0 || done == added || done == total) {
                        checkpoint("$stage $done/$total")
                    }
                }
            }
            record(report.toString())
            if (added > 0) checkpoint("released")
            assertEquals(added * 2, progress)
            previousWd.forEach { (id, feature) -> assertSame(feature, engine.wd[id]) }
            previousMobile.forEach { (id, feature) -> assertSame(feature, engine.mobile[id]) }
            val ids = items.map { it.contentUri.toString() }
            for (model in listOf(engine.wd, engine.mobile)) {
                val vectors = ids.associateWith { checkNotNull(model[it]).vector }
                val candidates = vectors - ids.take(2).toSet()
                val counts = ids.take(2).mapIndexed { i, seed ->
                    val top = wdTopTen(vectors.getValue(seed), candidates)
                    assertEquals(10, top.size)
                    top.count { ids.indexOf(it) % 2 == i }
                }
                if (added > 0) record("same shape in top 10 (${if (model === engine.wd) "WD" else "MobileNet"}) = $counts")
            }
            if (added > 0) record("WD items with suggestions=${engine.wd.values.count { !it?.tags.isNullOrEmpty() }}")
        }
        verify(32)
        verify(0)
        if (InstrumentationRegistry.getArguments().getString("large") == "true") {
            repeat(270) { items += fixture(items.size) }
            verify(270)
        }
    }

    @Test fun cancel() = trial { engine ->
        val items = List(3) { fixture(it) }
        coroutineScope {
            val task = launch {
                engine.run(items, originalPair) { _, done, _ -> if (done == 1) coroutineContext.cancel() }
            }
            task.join()
            assertTrue(task.isCancelled)
            assertEquals(1, engine.wd.size + engine.mobile.size)
        }
    }

    @Test fun dinoReference() = trial(TrialModel.DINO) { engine ->
        // Test desktop ORT reference values on a known solid RGB image, through MediaStore.
        val item = createImage(Bitmap.createBitmap(224, 224, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(65, 125, 232))
        })
        checkpoint("before DINO")
        val report = engine.run(listOf(item), setOf(TrialModel.DINO)) { _, _, _ -> }
        record(report.toString())
        checkpoint("released")
        val feature = checkNotNull(engine.dino[item.contentUri.toString()])
        val style = checkNotNull(feature.style)
        assertEquals(384, feature.vector.size)
        assertEquals(768, style.size)
        assertArrayEquals(floatArrayOf(.068536f, .034213f, .080415f, -.010583f),
            feature.vector.copyOf(4), .0001f)
        assertArrayEquals(floatArrayOf(.002088f, .009817f, -.000149f, .001859f),
            style.copyOf(4), .0001f)
        assertArrayEquals(floatArrayOf(.01295f, .100104f, .018455f, .015001f),
            style.copyOfRange(384, 388), .0001f)
    }

    // Invoke once per model in a fresh instrumentation process to isolate VmHWM.
    @Test fun illustrations() {
        val args = InstrumentationRegistry.getArguments()
        val model = TrialModel.valueOf(args.getString("model") ?: "DINO")
        trial(model) { engine ->
            val samples = DinoSamples.queries + DinoSamples.candidates
            val items = samples.map { createImage(it.draw()) }
            val ids = items.map { it.contentUri.toString() }
            val features = when (model) {
                TrialModel.DINO -> engine.dino
                TrialModel.MOBILE -> engine.mobile
                TrialModel.WD -> engine.wd
            }
            checkpoint("$model baseline")
            val report = engine.run(items, setOf(model)) { _, done, total ->
                assertEquals(items.size, total)
                if (done == 1 || done == total || done % 12 == 0 && done > 0) checkpoint("$model $done")
            }
            record(report.toString())
            checkpoint("$model released")
            assertEquals(36, features.values.count { it != null })
            val modes = if (model == TrialModel.DINO) DinoMode.entries else listOf(DinoMode.CONTENT)
            for (mode in modes) {
                val vectors = ids.map { id ->
                    val f = checkNotNull(features[id])
                    if (model == TrialModel.DINO) dinoVector(f, mode) else f.vector
                }
                val pool = DinoSamples.queries.size until samples.size
                val candidates = pool.associate { it.toString() to vectors[it] }
                val counts = DinoSamples.queries.mapIndexed { index, query ->
                    val top = wdTopTen(vectors[index], candidates).map { samples[it.toInt()] }
                    assertEquals(10, top.size)
                    listOf(top.count { it.content == query.content },
                        top.count { it.style == query.style },
                        top.count { it.content != query.content && it.style != query.style },
                        top.indexOfFirst { it.content == query.content && it.style == query.style } + 1,
                        top.take(3).count { it.content == query.content },
                        top.take(3).count { it.style == query.style })
                }
                record("$model $mode content10/style10/neither10/bothRankOr0/content3/style3=$counts")
            }
            val before = features.toMap()
            val cached = engine.run(items, setOf(model)) { _, _, _ -> error("unexpected extraction") }
            record("$model cache ms=${cached.elapsedMs}")
            if (args.getString("large") == "true" && model == TrialModel.DINO) {
                val extra = List(270) { fixture(it) }
                checkpoint("before expansion")
                val expanded = engine.run(items + extra, setOf(model)) { _, done, total ->
                    assertEquals(extra.size, total)
                    if (done > 0 && done % 45 == 0) checkpoint("DINO added $done")
                }
                record(expanded.toString())
                checkpoint("after expansion")
                assertEquals(270, expanded.dino.success)
            }
            before.forEach { (id, value) -> assertSame(value, features[id]) }
        }
    }

    @Test fun dinoCancel() = trial(TrialModel.DINO) { engine ->
        val items = List(3) { fixture(it) }
        coroutineScope {
            val task = launch {
                engine.run(items, setOf(TrialModel.DINO)) { _, done, _ ->
                    if (done == 1) coroutineContext.cancel()
                }
            }
            task.join()
            assertTrue(task.isCancelled)
            assertEquals(1, engine.dino.size)
            val rest = engine.run(items, setOf(TrialModel.DINO)) { _, _, _ -> }
            assertEquals(2, rest.dino.success)
        }
    }

    private fun trial(model: TrialModel = TrialModel.WD, block: suspend (WdTrialEngine) -> Unit) {
        val dir = if (model == TrialModel.DINO) "dinov2-small" else "wd-vit-v3"
        if (model != TrialModel.MOBILE) assumeTrue("Model required", File(context.noBackupFilesDir, "$dir/model.onnx").isFile)
        try {
            runBlocking { block(WdTrialEngine(context)) }
        } finally {
            val removed = created.count { runCatching { resolver.delete(it, null, null) }.getOrNull() == 1 }
            assertEquals(created.size, removed)
        }
    }

    private fun fixture(index: Int): MediaItem =
        createImage(Bitmap.createBitmap(640, 384, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.HSVToColor(floatArrayOf((index / 4 * 37f + 211f) % 360f, 0.7f, 0.9f))
                strokeWidth = 9f
            }
            canvas.rotate((index / 2 * 7f) % 180f, 320f, 192f)
            if (index % 2 == 0) canvas.drawCircle(320f, 192f, 126f, paint)
            else canvas.drawRect(200f, 72f, 440f, 312f, paint)
            paint.color = Color.DKGRAY
            canvas.drawLine(145f, 146f, 495f, 238f, paint)
        })

    // Pending rows belong to this app alone. Do not publish them or query the gallery.
    private fun createImage(bitmap: Bitmap): MediaItem {
        try {
            val name = "trial-${UUID.randomUUID()}.png"
            val uri = checkNotNull(resolver.insert(Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(Media.DISPLAY_NAME, name)
                put(Media.MIME_TYPE, "image/png")
                put(Media.RELATIVE_PATH, "Pictures")
                put(Media.IS_PENDING, 1)
            }))
            created += uri
            checkNotNull(resolver.openOutputStream(uri)).use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            return MediaItem(ContentUris.parseId(uri), name, "", 0, 0, "image/png", MediaType.IMAGE)
        } finally {
            bitmap.recycle()
        }
    }
}
