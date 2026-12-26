package com.example.localgallery

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Base64
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val GENERAL_COUNT = 8_106
private const val FIRST_GENERAL = 4

// Weight-free ONNX graph, IR 8, opset 13. x[n,768], w[8106,768], b[8106].
// z = Gemm(x,w,b,transB=1), y[n,8106] = Sigmoid(z).
private const val HEAD_GRAPH =
    "CAg6jwEKIQoBeAoBdwoBYhIBeiIER2VtbSoNCgZ0cmFuc0IYAaABAgoPCgF6EgF5IgdTaWdtb2lkEgJ3ZFoV" +
    "CgF4EhAKDggBEgoKAxIBbgoDCIAGWhUKAXcSEAoOCAESCgoDCKo/CgMIgAZaEAoBYhILCgkIARIFCgMIqj9i" +
    "FQoBeRIQCg4IARIKCgMSAW4KAwiqP0IECgAQDQ=="

private fun RandomAccessFile.floats(offset: Long, count: Int): FloatBuffer {
    val bytes = ByteBuffer.allocateDirect(count * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    channel.position(offset)
    while (bytes.hasRemaining()) {
        if (channel.read(bytes) <= 0) throw WdProblem("无法读取 WD 标签权重。")
    }
    bytes.flip()
    return bytes.asFloatBuffer()
}

internal suspend fun <T> withCachedWdTagger(
    context: Context, block: suspend (WdCachedTagger) -> T
): T = withContext(Dispatchers.IO) {
    val folder = File(context.noBackupFilesDir, "wd-vit-v3")
    val model = File(folder, "model.onnx")
    val csv = File(folder, "tags_info.csv")
    // These raw_data offsets are specific to this exact graph and CSV row order.
    model.verify(MODEL_HASH)
    csv.verify(CSV_HASH)
    val tags = WdTags.read(csv.reader())
    currentCoroutineContext().ensureActive()
    val env = OrtEnvironment.getEnvironment()
    RandomAccessFile(model, "r").use { file ->
        val gamma = file.floats(5_380_156L, WD_VECTOR_SIZE)
        val beta = file.floats(5_383_261L, WD_VECTOR_SIZE)
        // core_model.head.weight and .bias, skipping the four rating rows.
        val weights = file.floats(5_386_375L + FIRST_GENERAL * WD_VECTOR_SIZE * 4, GENERAL_COUNT * WD_VECTOR_SIZE)
        val bias = file.floats(38_751_402L + FIRST_GENERAL * 4, GENERAL_COUNT)
        currentCoroutineContext().ensureActive()
        val shape = longArrayOf(GENERAL_COUNT.toLong(), WD_VECTOR_SIZE.toLong())
        OnnxTensor.createTensor(env, weights, shape).use { w ->
            OnnxTensor.createTensor(env, bias, longArrayOf(GENERAL_COUNT.toLong())).use { b ->
                OrtSession.SessionOptions().use { options ->
                    options.setIntraOpNumThreads(2)
                    options.setInterOpNumThreads(1)
                    env.createSession(Base64.getDecoder().decode(HEAD_GRAPH), options).use { session ->
                        block(WdCachedTagger(env, session, tags, gamma, beta, w, b))
                    }
                }
            }
        }
    }
}

internal class WdCachedTagger(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val tags: WdTags,
    gamma: FloatBuffer,
    beta: FloatBuffer,
    private val weights: OnnxTensor,
    private val bias: OnnxTensor
) {
    private val reciprocal = DoubleArray(WD_VECTOR_SIZE) { 1.0 / gamma[it] }
    private val shift = DoubleArray(WD_VECTOR_SIZE) { beta[it] * reciprocal[it] }
    private val offset = shift.sum()

    // Each token before LayerNorm's affine transform has zero channel mean.
    // ReduceMean preserves this constraint. For cached unit u, the original x=r*u
    // satisfies sum((x-beta)/gamma)=0. Solve for r in double precision.
    private fun restore(unit: FloatArray): FloatArray? {
        if (unit.size != WD_VECTOR_SIZE) return null
        val norm2 = unit.sumOf { it.toDouble() * it }
        if (!norm2.isFinite() || abs(norm2 - 1.0) >= 0.001) return null
        val scale = offset / unit.indices.sumOf { unit[it] * reciprocal[it] }
        if (!scale.isFinite() || scale <= 0.0) return null
        var energy = 0.0
        val raw = FloatArray(WD_VECTOR_SIZE) { i ->
            val value = scale * unit[i]
            val normalized = value * reciprocal[i] - shift[i]
            energy += normalized * normalized
            value.toFloat()
        }
        // Averaging normalized tokens cannot increase their mean squared norm.
        return raw.takeIf { energy <= WD_VECTOR_SIZE * 1.001 }
    }

    fun predict(vectors: List<FloatArray>): List<List<String>> {
        require(vectors.size in 1..32)
        val result = MutableList<List<String>>(vectors.size) { emptyList() }
        val rows = mutableListOf<Int>()
        val buffer = ByteBuffer.allocateDirect(vectors.size * WD_VECTOR_SIZE * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        for ((index, unit) in vectors.withIndex()) {
            val raw = restore(unit) ?: continue
            rows.add(index)
            buffer.put(raw)
        }
        if (rows.isEmpty()) return result
        buffer.flip()
        val shape = longArrayOf(rows.size.toLong(), WD_VECTOR_SIZE.toLong())
        OnnxTensor.createTensor(env, buffer, shape).use { input ->
            session.run(mapOf("x" to input, "w" to weights, "b" to bias)).use { output ->
                val probabilities = (output[0] as OnnxTensor).floatBuffer
                val scores = FloatArray(WD_TAG_COUNT)
                for (index in rows) {
                    probabilities.get(scores, FIRST_GENERAL, GENERAL_COUNT)
                    val ranked = try {
                        tags.suggestions(scores, limit = GENERAL_COUNT)
                    } catch (_: IllegalArgumentException) {
                        continue
                    }
                    result[index] = ranked.asSequence().mapNotNull(PhotoTagIndex::normalize)
                        .distinct().take(12).toList()
                }
            }
        }
        return result
    }
}
