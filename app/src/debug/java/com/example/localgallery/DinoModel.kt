package com.example.localgallery

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// Xenova/dinov2-small FP32, outputs selected by tools/export_dino_trial.py.
private const val HASH = "4449c5faaecf741ec346e23b9f41e10ba74920c5e24e792cd5c375b1979cfcd9"
private const val PATCHES = "/encoder/layer.6/norm1/Div_output_0"
private const val WIDTH = 384
private const val GRID = 16
private const val SIDE = 224

internal enum class DinoMode { COMBINED, CONTENT, STYLE }

// Both branches have unit length, so cosine on the concatenation is the mean
// of the two cosines. Switching views never runs the network again.
internal fun dinoVector(feature: WdFeature, mode: DinoMode): FloatArray = when (mode) {
    DinoMode.CONTENT -> feature.vector
    DinoMode.STYLE -> checkNotNull(feature.style)
    DinoMode.COMBINED -> feature.vector + checkNotNull(feature.style)
}

private fun FloatArray.normalized(): FloatArray {
    if (!isValidVector(this)) throw WdProblem("DINOv2 返回无效特征。", invalidFeature = true)
    val norm = sqrt(sumOf { it.toDouble() * it })
    for (i in indices) this[i] = (this[i] / norm).toFloat()
    return this
}

// Channel mean and population standard deviation over block 6 patch tokens.
// Discard CLS and patches wholly outside the original picture after letterboxing.
internal fun dinoStyle(tokens: FloatBuffer, width: Int, height: Int): FloatArray {
    val side = maxOf(width, height)
    val left = (side - width) / 2
    val top = (side - height) / 2
    val sums = DoubleArray(WIDTH)
    val squares = DoubleArray(WIDTH)
    var count = 0
    for (y in 0 until GRID) {
        if ((y + 1) * side <= top * GRID || y * side >= (top + height) * GRID) continue
        for (x in 0 until GRID) {
            if ((x + 1) * side <= left * GRID || x * side >= (left + width) * GRID) continue
            val offset = (1 + y * GRID + x) * WIDTH
            for (c in 0 until WIDTH) {
                val v = tokens.get(offset + c).toDouble()
                sums[c] += v
                squares[c] += v * v
            }
            count++
        }
    }
    val vector = FloatArray(2 * WIDTH)
    for (c in 0 until WIDTH) {
        val mean = sums[c] / count
        vector[c] = mean.toFloat()
        vector[c + WIDTH] = sqrt(maxOf(0.0, squares[c] / count - mean * mean)).toFloat()
    }
    return vector.normalized()
}

internal suspend fun <T> withDinoModel(
    context: Context,
    onVerified: () -> Unit,
    block: suspend (DinoModel) -> T
): T {
    val graph = File(context.noBackupFilesDir, "dinov2-small/model.onnx")
    graph.verify(HASH)
    currentCoroutineContext().ensureActive()
    onVerified()
    val env = OrtEnvironment.getEnvironment()
    return OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(2)
        options.setInterOpNumThreads(1)
        env.createSession(graph.absolutePath, options).use { session ->
            block(DinoModel(env, session))
        }
    }
}

internal class DinoModel(private val env: OrtEnvironment, private val session: OrtSession) {
    private val shape = longArrayOf(1, 3, 224, 224)
    private val pixels = IntArray(SIDE * SIDE)
    private val buffer = ByteBuffer.allocateDirect(SIDE * SIDE * 3 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val means = floatArrayOf(.485f, .456f, .406f)
    private val scales = floatArrayOf(.229f, .224f, .225f)

    init {
        fun TensorInfo?.matches(dims: LongArray) = this != null && type == OnnxJavaType.FLOAT &&
            shape.contentEquals(dims)
        val inputs = session.inputInfo
        val outputs = session.outputInfo
        if (inputs.size != 1 || outputs.size != 2 ||
            !(inputs["pixel_values"]?.info as? TensorInfo).matches(shape) ||
            !(outputs["content"]?.info as? TensorInfo).matches(longArrayOf(1, 384)) ||
            !(outputs[PATCHES]?.info as? TensorInfo).matches(longArrayOf(1, 257, 384))
        ) throw WdProblem("DINOv2 输入或双输出不匹配，请预置已导出的模型。")
    }

    suspend fun extract(context: Context, item: MediaItem): WdFeature? {
        val bitmap = trialBitmap(context, item.contentUri, SIDE) ?: return null
        val width = bitmap.width
        val height = bitmap.height
        try {
            prepareWdPixels(bitmap, pixels, SIDE)
        } finally {
            bitmap.recycle()
        }
        currentCoroutineContext().ensureActive()
        return predict(pixels, width, height)
    }

    fun predict(argb: IntArray, width: Int, height: Int): WdFeature {
        require(argb.size == pixels.size && width > 0 && height > 0)
        buffer.clear()
        for (c in 0..2) {
            val shift = 16 - c * 8
            for (pixel in argb) {
                buffer.put((((pixel ushr shift) and 255) / 255f - means[c]) / scales[c])
            }
        }
        buffer.flip()
        OnnxTensor.createTensor(env, buffer, shape).use { input ->
            session.run(mapOf("pixel_values" to input)).use { result ->
                val cls = (result.get("content").get() as OnnxTensor).floatBuffer
                val tokens = (result.get(PATCHES).get() as OnnxTensor).floatBuffer
                val content = FloatArray(WIDTH).also { cls.get(it) }.normalized()
                return WdFeature(content, style = dinoStyle(tokens, width, height))
            }
        }
    }
}
