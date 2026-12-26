package com.example.localgallery

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// deepghs/wd14_tagger_with_embeddings @ 4ec31f2aeabf66353f3ee3ccd20d2f07e716851b
// SmilingWolf/wd-vit-tagger-v3, original (not inverse) graph and its row-ordered vocabulary.
internal const val MODEL_HASH = "6d1bef6b8d319838133489014666f368e9bd63c9a7b475ee5cb1bd557a10f916"
internal const val CSV_HASH = "ccca34987f2320b189768c896e297b43b379cf309f4ef12bedbbc60a8ce27d51"
private const val SIDE = 448
private const val VECTOR = "/core_model/ReduceMean_output_0"

internal class WdProblem(message: String, val invalidFeature: Boolean = false) : Exception(message)

internal suspend fun File.verify(hash: String) {
    if (!isFile) throw WdProblem("缺少 $name，请用 adb 预置到 no_backup/${parentFile?.name}。")
    val digest = MessageDigest.getInstance("SHA-256")
    try {
        inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
    } catch (_: IOException) {
        throw WdProblem("$name 读取失败，请检查预置文件。")
    }
    if (digest.digest().joinToString("") { "%02x".format(it) } != hash)
        throw WdProblem("${parentFile?.name}/$name 的 SHA-256 校验失败，请重新预置同一版本的文件。")
}

internal suspend fun <T> withWdModel(
    context: Context,
    onVerified: () -> Unit,
    block: suspend (WdModel) -> T
): T {
    val folder = File(context.noBackupFilesDir, "wd-vit-v3")
    val graph = File(folder, "model.onnx")
    val csv = File(folder, "tags_info.csv")
    graph.verify(MODEL_HASH)
    csv.verify(CSV_HASH)
    val tags = WdTags.read(csv.reader())
    currentCoroutineContext().ensureActive()
    onVerified()
    val env = OrtEnvironment.getEnvironment()
    return OrtSession.SessionOptions().use { options ->
        // A single image at a time. More than four workers slowed sustained WD runs.
        options.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        options.setInterOpNumThreads(1)
        // Release large intermediate allocations instead of retaining them for the whole scan.
        options.setCPUArenaAllocator(false)
        env.createSession(graph.absolutePath, options).use { session ->
            block(WdModel(env, session, tags))
        }
    }
}

internal class WdModel(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val tags: WdTags
) {
    private val shape = longArrayOf(1, SIDE.toLong(), SIDE.toLong(), 3)
    private val buffer = ByteBuffer.allocateDirect(SIDE * SIDE * 3 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val pixels = IntArray(SIDE * SIDE)

    init {
        val inputs = session.inputInfo
        val outputs = session.outputInfo
        fun TensorInfo?.matches(expected: LongArray) = this != null && type == OnnxJavaType.FLOAT &&
            shape.size == expected.size && (shape[0] == 1L || shape[0] == -1L) &&
            shape.drop(1) == expected.drop(1)
        if (inputs.size != 1 || outputs.size != 2 ||
            !(inputs["input"]?.info as? TensorInfo).matches(shape) ||
            !(outputs["output"]?.info as? TensorInfo).matches(longArrayOf(1, WD_TAG_COUNT.toLong())) ||
            !(outputs[VECTOR]?.info as? TensorInfo).matches(longArrayOf(1, WD_VECTOR_SIZE.toLong()))
        ) throw WdProblem("WD 输入或双输出名称、形状、类型不匹配。")
    }

    suspend fun extract(context: Context, item: MediaItem, includeTags: Boolean = true): WdFeature? {
        val bitmap = trialBitmap(context, item.contentUri, SIDE) ?: return null
        try {
            prepareWdPixels(bitmap, pixels)
        } finally {
            bitmap.recycle()
        }
        currentCoroutineContext().ensureActive()
        return predict(pixels, includeTags)
    }

    fun predict(argb: IntArray, includeTags: Boolean = true): WdFeature {
        buffer.clear()
        for (pixel in argb) {
            buffer.put((pixel and 255).toFloat())
            buffer.put(((pixel ushr 8) and 255).toFloat())
            buffer.put(((pixel ushr 16) and 255).toFloat())
        }
        buffer.flip()
        OnnxTensor.createTensor(env, buffer, shape).use { input ->
            val outputs = if (includeTags) setOf(VECTOR, "output") else setOf(VECTOR)
            session.run(mapOf("input" to input), outputs).use { result ->
                fun floats(name: String, width: Int): FloatArray {
                    val tensor = result.get(name).orElse(null) as? OnnxTensor
                    if (tensor == null || tensor.info.type != OnnxJavaType.FLOAT ||
                        !tensor.info.shape.contentEquals(longArrayOf(1, width.toLong()))
                    ) throw WdProblem("WD 双输出维度不匹配。")
                    return FloatArray(width).also { tensor.floatBuffer.get(it) }
                }
                val vector = floats(VECTOR, WD_VECTOR_SIZE)
                if (!isValidVector(vector)) throw WdProblem("WD 返回了无效向量。", invalidFeature = true)
                return if (includeTags) WdFeature(vector, tags.suggestions(floats("output", WD_TAG_COUNT)))
                    else WdFeature(vector)
            }
        }
    }
}

internal fun trialBitmap(context: Context, uri: Uri, side: Int): Bitmap? = try {
    decodeSample(context, uri, side)
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private fun decodeSample(context: Context, uri: Uri, side: Int): Bitmap? {
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= 28) {
        // ImageDecoder applies EXIF orientation, including mirrored orientations.
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            if (info.isAnimated) throw IOException()
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            decoder.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / side))
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = Integer.highestOneBit(maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / side))
    }
    val exif = resolver.openInputStream(uri)?.use { ExifInterface(it) }
    val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: return null
    if (exif == null || (!exif.isFlipped && exif.rotationDegrees == 0)) return raw
    val matrix = Matrix().apply {
        if (exif.isFlipped) postScale(-1f, 1f)
        postRotate(exif.rotationDegrees.toFloat())
    }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        .also { if (it !== raw) raw.recycle() }
}

internal fun prepareWdPixels(bitmap: Bitmap, pixels: IntArray, side: Int = SIDE) {
    val size = maxOf(bitmap.width, bitmap.height)
    val square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(square)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, ((size - bitmap.width) / 2).toFloat(),
            ((size - bitmap.height) / 2).toFloat(), null)
        val rgb = if (size == side) pixels else IntArray(size * size)
        square.getPixels(rgb, 0, size, 0, 0, size, size)
        if (size != side) resizeWdSquare(rgb, size, pixels, side)
    } finally {
        square.recycle()
    }
}

// Separable bicubic filtering as in the upstream Pillow preprocessing. The same
// coefficients apply to both axes. Transpose each pass to keep source reads contiguous.
internal fun resizeWdSquare(rgb: IntArray, size: Int, out: IntArray, target: Int) {
    val scale = size.toDouble() / target
    val width = maxOf(1.0, scale)
    val temp = IntArray(size * target)
    val starts = IntArray(target)
    val kernels = Array(target) { x ->
        val center = (x + 0.5) * scale - 0.5
        val start = maxOf(0, ceil(center - 2 * width).toInt())
        starts[x] = start
        val end = minOf(size, ceil(center + 2 * width).toInt())
        val weights = DoubleArray(end - start) { i ->
            val d = abs(start + i - center) / width
            if (d < 1) (1.5 * d - 2.5) * d * d + 1
            else ((-0.5 * d + 2.5) * d - 4) * d + 2
        }
        val sum = weights.sum()
        for (i in weights.indices) weights[i] /= sum
        weights
    }
    fun pass(src: IntArray, dest: IntArray, rows: Int) {
        for (x in kernels.indices) {
            val weights = kernels[x]
            for (y in 0 until rows) {
                var r = 0.0
                var g = 0.0
                var b = 0.0
                val offset = y * size + starts[x]
                for (i in weights.indices) {
                    val p = src[offset + i]
                    r += weights[i] * ((p ushr 16) and 255)
                    g += weights[i] * ((p ushr 8) and 255)
                    b += weights[i] * (p and 255)
                }
                dest[x * rows + y] = (r.roundToInt().coerceIn(0, 255) shl 16) or
                    (g.roundToInt().coerceIn(0, 255) shl 8) or b.roundToInt().coerceIn(0, 255)
            }
        }
    }
    pass(rgb, temp, size)
    pass(temp, out, target)
}
