package com.example.localgallery

import java.io.Reader
import kotlin.math.sqrt
import kotlin.random.Random

internal const val WD_TAG_COUNT = 10_861
internal const val WD_VECTOR_SIZE = 768
// ARM CPU output on JER-AN10 reached -5.96e-8 at the lower sigmoid endpoint.
internal const val WD_PROBABILITY_EPSILON = 1e-6f

internal data class WdSample(val seeds: List<String>, val candidates: List<String>)

internal fun wdSample(
    eligible: Collection<String>,
    favorites: Set<String>,
    seedLimit: Int = 10,
    candidateLimit: Int = 300
): WdSample {
    // Partition before limiting so even hearts outside the query set stay out of the results.
    val (seeds, candidates) = eligible.toSortedSet().partition { it in favorites }
    val random = Random(0x5744)
    return WdSample(
        seeds.shuffled(random).take(seedLimit),
        candidates.shuffled(random).take(candidateLimit)
    )
}

internal class WdTags private constructor(private val generalNames: List<String?>) {
    companion object {
        // One name includes an escaped quote. Stop before the comma-rich aliases column.
        private val rowPrefix = Regex("""^\d+,("(?:[^"]|"")*"|[^",]+),(\d+),""")

        fun read(reader: Reader): WdTags = reader.buffered().use { input ->
            require(input.readLine() == "tag_id,name,category,count,aliases,is_core,is_attire") {
                "tags_info.csv 表头不匹配"
            }
            // This export has 4 ratings, 8,106 general tags, then 2,751 characters.
            // Keep output offsets intact, including a null slot for each hidden category.
            val names = input.lineSequence().mapIndexed { index, line ->
                val row = requireNotNull(rowPrefix.find(line)) { "tags_info.csv 行格式错误" }
                val expected = when {
                    index < 4 -> "9"
                    index < 4 + 8106 -> "0"
                    else -> "4"
                }
                require(row.groupValues[2] == expected) { "tags_info.csv 类别或行序不匹配" }
                val name = row.groupValues[1].removeSurrounding("\"").replace("\"\"", "\"")
                require(name.isNotBlank()) { "tags_info.csv 含空标签" }
                name.takeIf { expected == "0" }
            }.toList()
            require(names.size == WD_TAG_COUNT) { "tags_info.csv 应有 $WD_TAG_COUNT 个标签" }
            WdTags(names)
        }
    }

    fun suggestions(scores: FloatArray, limit: Int = 5): List<String> {
        require(scores.size == WD_TAG_COUNT) { "WD 标签分数数量不匹配" }
        require(scores.all {
            it.isFinite() && it >= -WD_PROBABILITY_EPSILON && it <= 1f + WD_PROBABILITY_EPSILON
        }) { "WD 标签概率无效" }
        return scores.indices.filter { generalNames[it] != null && scores[it] >= 0.35f }
            .sortedByDescending { scores[it] }
            .take(limit)
            .mapNotNull { generalNames[it] }
    }
}

internal fun isValidVector(vector: FloatArray): Boolean =
    vector.all { it.isFinite() } && vector.any { it != 0f }

internal fun wdTopTen(seed: FloatArray, candidates: Map<String, FloatArray>): List<String> {
    if (!isValidVector(seed)) return emptyList()
    val seedNormSquared = seed.sumOf { it.toDouble() * it }
    return candidates.mapNotNull { (id, vector) ->
        if (vector.size != seed.size || !isValidVector(vector)) return@mapNotNull null
        var dot = 0.0
        var normSquared = 0.0
        for (index in vector.indices) {
            val value = vector[index].toDouble()
            dot += seed[index] * value
            normSquared += value * value
        }
        id to dot / sqrt(seedNormSquared * normSquared)
    }.sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
        .take(10)
        .map { it.first }
}
