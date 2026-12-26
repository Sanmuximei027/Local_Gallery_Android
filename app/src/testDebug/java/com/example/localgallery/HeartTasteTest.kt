package com.example.localgallery

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartTasteTest {
    private val x = floatArrayOf(1f, 0f)
    private val y = floatArrayOf(0f, 1f)

    @Test fun opposingInterestsSurviveEvenWhenTheirOverallMeanIsZero() {
        val opposite = floatArrayOf(-1f, 0f)
        val taste = HeartTaste()
        repeat(8) {
            taste.addHeart(x)
            taste.addHeart(opposite)
        }
        val a = taste.score(1, x)
        val b = taste.score(2, opposite)
        assertTrue(a.group != b.group)
        assertEquals(listOf(1L, 2L, 3L), rankedHearts(listOf(taste.score(3, y), b, a)))
    }

    @Test fun multipleCloseHeartsBeatAnAccidentalExactMatch() {
        val taste = HeartTaste()
        repeat(10) { taste.addHeart(x) }
        taste.addHeart(y)
        val close = floatArrayOf(.96f, .28f)
        assertTrue(taste.score(1, close).score > taste.score(2, y).score)
        taste.addHeart(y)
        assertTrue(taste.score(1, close).score < taste.score(2, y).score)
    }

    @Test fun includesLateHeartsForBothModelSizesAndDoesNotKeepCallerBuffers() {
        for (dimensions in listOf(768, 1152)) {
            val taste = HeartTaste()
            val buffer = FloatArray(dimensions)
            buffer[0] = 1f
            repeat(500) { taste.addHeart(buffer) }
            buffer[0] = 0f
            buffer[1] = 1f
            repeat(2) { taste.addHeart(buffer) }
            val late = taste.score(3, buffer)
            buffer[0] = 1f
            buffer[1] = 0f
            val early = taste.score(7, buffer)
            assertTrue(late.group != early.group)
            assertEquals(1f, late.score, 1e-6f)
            assertEquals(1f, early.score, 1e-6f)
        }
    }

    @Test fun rebuildingInStableOrderReproducesTheScores() {
        fun rebuild(): List<TasteMatch> {
            val taste = HeartTaste()
            repeat(1000) { i ->
                val angle = i * 0.017
                taste.addHeart(floatArrayOf(cos(angle).toFloat(), sin(angle).toFloat()))
            }
            return listOf(taste.score(1, x), taste.score(2, y))
        }
        assertEquals(rebuild(), rebuild())
    }

    @Test fun diverseNearTiesKeepPriorityOverWeakGroupsAndAllCandidatesRemainAvailable() {
        val majority = (1L..550L).map { TasteMatch(it, 0, .91f) }
        val pool = majority + TasteMatch(551, 1, .88f) + TasteMatch(552, 2, .1f)
        val order = rankedHearts(pool.reversed())
        assertEquals(listOf(1L, 2L, 551L, 3L), order.take(4))
        assertEquals(552L, order.last())
        assertEquals(552, order.size)
        assertEquals((1L..552L).toSet(), order.toSet())
        assertEquals(order, rankedHearts(pool))
    }

    @Test fun emptyAndMixedModelsCannotProduceMatches() {
        val taste = HeartTaste()
        assertTrue(rankedHearts(emptyList()).isEmpty())
        assertThrows(IllegalStateException::class.java) { taste.score(1, x) }
        taste.addHeart(x)
        assertEquals(0f, taste.score(1, y).score, 1e-6f)
        assertThrows(IllegalArgumentException::class.java) { taste.score(1, floatArrayOf(1f)) }
        assertThrows(IllegalArgumentException::class.java) { taste.addHeart(floatArrayOf(1f)) }
    }
}
