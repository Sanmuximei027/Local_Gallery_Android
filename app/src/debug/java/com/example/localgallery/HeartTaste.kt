package com.example.localgallery

import kotlin.math.sqrt
import kotlin.random.Random

internal data class TasteMatch(val id: Long, val group: Int, val score: Float)

private fun dot(a: FloatArray, b: FloatArray): Float {
    var value = 0f
    for (i in a.indices) value += a[i] * b[i]
    return value
}

// Feed unit-length hearts in stable ID order before scoring any candidates.
// Keep a running sum for every interest, plus four examples per interest at most.
// This bounds both memory and work per candidate independently of gallery size.
internal class HeartTaste {
    private class Interest(dimensions: Int) {
        val sum = FloatArray(dimensions)
        val center = FloatArray(dimensions)
        val examples = ArrayList<FloatArray>(4)
        var count = 0

        fun add(vector: FloatArray, random: Random) {
            for (i in sum.indices) sum[i] += vector[i]
            val length = sqrt(dot(sum, sum))
            if (length > 0f) {
                for (i in center.indices) center[i] = sum[i] / length
            }
            // Reservoir sampling gives late hearts the same chance as early ones.
            count++
            if (examples.size < 4) examples.add(vector.copyOf())
            else {
                val slot = random.nextInt(count)
                if (slot < examples.size) vector.copyInto(examples[slot])
            }
        }
    }

    private val random = Random(0x485254)
    private val groups = ArrayList<Interest>(12)
    private var total = FloatArray(0)
    private var count = 0

    fun addHeart(vector: FloatArray) {
        if (count == 0) total = FloatArray(vector.size)
        require(vector.size == total.size && vector.isNotEmpty())
        for (i in vector.indices) total[i] += vector[i]
        count++
        val nearest = groups.maxByOrNull { dot(it.center, vector) }
        // For unit vectors, the squared norm of their mean estimates how tightly
        // this particular collection clusters. Split at half that cosine distance
        // from a perfect match, keeping near-duplicates in the same group.
        val cohesion = dot(total, total) / count / count
        val split = minOf(.85f, (1f + cohesion) / 2f)
        val group = if (nearest == null || (groups.size < 12 && dot(nearest.center, vector) < split)) {
            Interest(vector.size).also { groups.add(it) }
        } else nearest
        group.add(vector, random)
    }

    fun score(id: Long, vector: FloatArray): TasteMatch {
        check(groups.isNotEmpty())
        require(vector.size == total.size)
        var best = -1
        var first = Float.NEGATIVE_INFINITY
        var second = Float.NEGATIVE_INFINITY
        for (i in groups.indices) {
            val value = dot(groups[i].center, vector)
            if (value > first) {
                second = first
                first = value
                best = i
            } else if (value > second) second = value
        }
        // Prefer a coherent interest backed by multiple similar hearts. A lone
        // outlier borrows its second vote from the next closest interest.
        val examples = groups[best].examples
        val support = if (examples.size == 1) {
            if (groups.size == 1) first else (first + second) / 2f
        } else {
            var top = Float.NEGATIVE_INFINITY
            var runnerUp = Float.NEGATIVE_INFINITY
            for (example in examples) {
                val value = dot(example, vector)
                runnerUp = maxOf(runnerUp, minOf(top, value))
                top = maxOf(top, value)
            }
            (top + runnerUp) / 2f
        }
        return TasteMatch(id, best, .6f * first + .4f * support)
    }
}

// A small, capped repetition penalty gives other close interests a chance near
// the top. No quota forces an unrelated image into the first page.
internal fun rankedHearts(matches: Collection<TasteMatch>): List<Long> {
    val counts = mutableMapOf<Int, Int>()
    return matches.sortedWith(compareByDescending<TasteMatch> { it.score }.thenBy { it.id })
        .map { match ->
            val repeats = counts[match.group] ?: 0
            counts[match.group] = repeats + 1
            match.copy(score = match.score - .02f * minOf(repeats, 5))
        }
        .sortedByDescending { it.score }
        .map { it.id }
}
