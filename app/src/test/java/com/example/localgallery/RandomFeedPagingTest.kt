package com.example.localgallery

import org.junit.Assert.assertEquals
import org.junit.Test

class RandomFeedPagingTest {
    @Test
    fun eachNewFooterAddsExactlyOneBatch() {
        assertEquals(30, RandomFeedPaging.nextCount(30, 95, 31))
        assertEquals(60, RandomFeedPaging.nextCount(30, 95, 32))
        assertEquals(60, RandomFeedPaging.nextCount(60, 95, 32))
        assertEquals(90, RandomFeedPaging.nextCount(60, 95, 62))
        assertEquals(95, RandomFeedPaging.nextCount(90, 95, 92))
    }
}
