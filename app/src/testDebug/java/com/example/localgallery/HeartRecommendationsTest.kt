package com.example.localgallery

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartRecommendationsTest {
    private val deck = HeartRecommendations(Random(29))
    private fun items(count: Int) = (1L..count.toLong()).map {
        MediaItem(it, "", "", 0, 0, "image/png", MediaType.IMAGE)
    }

    @Test fun reentryDrawsStrongUnseenMatchesAcrossBatches() {
        val ranked = items(300)
        val seen = mutableSetOf<Long>()
        repeat(10) {
            val firstChoices = ranked.filterNot { it.id in seen }.take(120)
            val page = deck.draw(ranked)
            assertEquals(30, page.size)
            assertTrue(firstChoices.containsAll(page))
            assertNotEquals(firstChoices.take(30), page)
            page.forEach { assertTrue(seen.add(it.id)) }
            deck.record(page)
        }
        assertEquals(300, seen.size)
    }

    @Test fun restoringOrRerankingKeepsThePageAndOnlyReplacesMissingPhotos() {
        val ranked = items(95)
        val page = deck.draw(ranked)
        deck.record(page)
        val saved = page.map { it.id }.toLongArray()
        assertEquals(page, deck.draw(ranked.reversed(), saved))
        val removed = page[8]
        val updated = deck.draw(ranked - removed, saved)
        assertEquals(page - removed, updated.dropLast(1))
        assertTrue(updated.last() !in page)
        assertEquals(30, updated.distinct().size)
        assertTrue(deck.draw(emptyList(), saved).isEmpty())
    }

    @Test fun smallPoolsRecycleTheFewestPossibleRecentImages() {
        val ranked = items(46)
        val first = deck.draw(ranked)
        deck.record(first)
        val second = deck.draw(ranked)
        assertEquals(14, second.intersect(first.toSet()).size)
        assertEquals(46, (first + second).distinct().size)
        assertEquals(30, second.distinct().size)
        deck.record(second)
        val small = ranked.take(2)
        val pair = deck.draw(small + small)
        assertEquals(small.toSet(), pair.toSet())
        deck.record(pair)
        assertEquals(pair.reversed(), deck.draw(small))
        assertEquals(small.take(1), deck.draw(small.take(1)))
    }

    @Test fun exhaustedPoolStillAvoidsTheImmediatelyPreviousBatch() {
        val ranked = items(60)
        var last = emptyList<MediaItem>()
        repeat(5) {
            val page = deck.draw(ranked)
            assertTrue(page.none { it in last })
            assertEquals(30, page.size)
            deck.record(page)
            last = page
        }
    }
}
