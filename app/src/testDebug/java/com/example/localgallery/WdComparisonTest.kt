package com.example.localgallery

import java.nio.FloatBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WdComparisonTest {
    @Test
    fun styleIgnoresClsAndPurePaddingAndUsesPopulationStdDev() {
        val input = FloatArray(257 * 384) { Float.NaN }
        // A 2:1 landscape occupies rows 4..11. The other rows and CLS are invalid on purpose.
        for (patch in 64 until 192) {
            val start = (patch + 1) * 384
            input.fill(0f, start, start + 384)
            input[start] = if (patch < 128) 1f else 3f
        }
        val style = dinoStyle(FloatBuffer.wrap(input), 224, 112)
        assertEquals(768, style.size)
        assertEquals(0.8944272f, style[0], 1e-6f)
        assertEquals(0.4472136f, style[384], 1e-6f)
        assertTrue(isValidVector(style))
        assertThrows(WdProblem::class.java) { dinoStyle(FloatBuffer.wrap(input), 224, 224) }
        assertThrows(WdProblem::class.java) { dinoStyle(FloatBuffer.allocate(input.size), 224, 224) }
    }

    @Test
    fun bicubicResizePreservesAxesAndChannels() {
        // Pillow BICUBIC reference on a non-symmetric 3x3 red gradient.
        val input = intArrayOf(0, 50, 100, 25, 100, 175, 50, 150, 250)
            .map { (it shl 16) or 0x4080 }.toIntArray()
        val out = IntArray(4)
        resizeWdSquare(input, 3, out, 2)
        assertEquals(listOf(25, 106, 71, 198), out.map { it ushr 16 })
        assertTrue(out.all { it and 0xffff == 0x4080 })
        val larger = IntArray(25)
        resizeWdSquare(input, 3, larger, 5)
        assertEquals(listOf(0, 13, 46, 80, 98), larger.take(5).map { it ushr 16 })
        assertEquals(255, larger.last() ushr 16)
    }

    @Test
    fun samplingIsStableAndExcludesAllHeartsBeforeLimiting() {
        val ids = (0..350).map(Int::toString)
        val hearts = ids.take(18).toSet() + "ineligible"
        val sample = wdSample(ids, hearts)
        assertEquals(sample, wdSample(ids.reversed() + ids, hearts))
        assertEquals(10, sample.seeds.toSet().size)
        assertTrue(sample.seeds.all { it in hearts && it in ids })
        assertEquals(300, sample.candidates.toSet().size)
        assertTrue(sample.candidates.none { it in hearts })
        assertEquals(sample.candidates.take(30), wdSample(ids, hearts, candidateLimit = 30).candidates)

        val small = wdSample(listOf("a", "b", "a", "c", "b"), setOf("b"))
        assertEquals(listOf("b"), small.seeds)
        assertEquals(setOf("a", "c"), small.candidates.toSet())
    }

    @Test
    fun suggestionsFollowRowOrderSkipHiddenCategoriesAndKeepAtMostFive() {
        val csv = buildString {
            appendLine("tag_id,name,category,count,aliases,is_core,is_attire")
            repeat(WD_TAG_COUNT) { i ->
                val category = when (i) {
                    in 0..3 -> 9
                    in 4..8109 -> 0
                    else -> 4
                }
                val name = if (i == 4) "\"a\"\"b\"" else "tag_$i"
                appendLine("${WD_TAG_COUNT - i},$name,$category,10,\"[a,b]\",False,False")
            }
        }
        val tags = WdTags.read(csv.reader())
        val scores = FloatArray(WD_TAG_COUNT)
        scores[0] = 1f
        scores[4] = 0.35f
        scores[5] = 0.349f
        scores[8109] = 0.52f
        scores[8110] = 0.99f
        assertEquals(listOf("tag_8109", "a\"b"), tags.suggestions(scores))
        for (i in 6..10) scores[i] = i / 10f
        assertEquals(listOf("tag_10", "tag_9", "tag_8", "tag_7", "tag_6"), tags.suggestions(scores))

        scores[12] = -5.9604645e-8f
        scores[0] = 1.0000001f
        assertEquals(listOf("tag_10", "tag_9", "tag_8", "tag_7", "tag_6"), tags.suggestions(scores))
        for (invalid in floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, -0.00001f, 1.00001f)) {
            scores[0] = invalid
            assertThrows(IllegalArgumentException::class.java) { tags.suggestions(scores) }
        }
        assertThrows(IllegalArgumentException::class.java) { tags.suggestions(FloatArray(1)) }
        assertThrows(IllegalArgumentException::class.java) { WdTags.read(csv.substringBefore('\n').reader()) }
        assertThrows(IllegalArgumentException::class.java) {
            WdTags.read(csv.replaceFirst(",9,10,", ",0,10,").reader())
        }
    }

    @Test
    fun rankingUsesOnlyTheSelectedHeartAndNormalizesLengths() {
        val x = floatArrayOf(1f, 0f)
        val y = floatArrayOf(0f, 1f)
        val pool = mapOf("x" to x, "y" to y, "diagonal" to floatArrayOf(90f, 90f))
        assertEquals(listOf("x", "diagonal", "y"), wdTopTen(x, pool))
        assertEquals(listOf("y", "diagonal", "x"), wdTopTen(y, pool))
        val tied = ('z' downTo 'a').associate { it.toString() to x }
        assertEquals(('a'..'j').map { it.toString() }, wdTopTen(x, tied))
    }

    @Test
    fun dinoModesAndBaselinesUseOnlySharedSuccesses() {
        val x = WdFeature(floatArrayOf(1f, 0f), style = floatArrayOf(1f, 0f))
        val y = WdFeature(floatArrayOf(0f, 1f), style = floatArrayOf(0f, 1f))
        val query = WdFeature(x.vector, style = y.style)
        val sample = WdSample(listOf("heart"), listOf("a", "b", "c", "d", "e"))
        val results = WdResults(
            emptyMap(), sample,
            wd = mapOf("heart" to x, "a" to x, "b" to y, "c" to x, "d" to null, "e" to y),
            mobile = mapOf("heart" to y, "a" to x, "b" to y, "c" to null, "d" to y, "e" to x),
            dino = mapOf("heart" to query, "a" to x, "b" to y, "c" to x, "d" to y, "e" to null)
        )
        val pool = sample.candidates
        assertEquals(listOf("a", "b"), pool.filter(results::common))
        assertEquals(listOf("a", "b"), results.ranked("heart", pool, TrialModel.WD))
        assertEquals(listOf("b", "a"), results.ranked("heart", pool, TrialModel.MOBILE))
        assertEquals(listOf("a", "b"), results.ranked("heart", pool, TrialModel.DINO, DinoMode.CONTENT))
        assertEquals(listOf("b", "a"), results.ranked("heart", pool, TrialModel.DINO, DinoMode.STYLE))
        assertEquals(setOf("a", "b"), results.ranked("heart", pool, TrialModel.DINO).toSet())

        val quick = results.copy(includeWd = false)
        assertEquals(listOf("a", "b", "d"), pool.filter(quick::common))
        assertTrue(quick.ranked("heart", pool, TrialModel.WD).isEmpty())
        assertTrue(results.ranked("d", pool, TrialModel.DINO).isEmpty())
    }

    @Test
    fun rejectsInvalidVectorsAndMismatchedDimensions() {
        val invalid = listOf(
            floatArrayOf(), floatArrayOf(-0f, 0f), floatArrayOf(1f, Float.NaN),
            floatArrayOf(Float.POSITIVE_INFINITY, 0f)
        )
        val seed = floatArrayOf(1f, 0f)
        invalid.forEach {
            assertFalse(isValidVector(it))
            assertTrue(wdTopTen(it, mapOf("a" to seed)).isEmpty())
        }
        val pool = invalid.mapIndexed { index, vector -> index.toString() to vector }.toMap() +
            mapOf("wrongSize" to floatArrayOf(1f), "ok" to floatArrayOf(Float.MIN_VALUE, 0f))
        assertEquals(listOf("ok"), wdTopTen(seed, pool))
    }
}
