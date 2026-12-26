package com.example.localgallery

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoLevelsTest {
    @Test fun grayIntervalSurvivesThumbCollisionsAndExtremes() {
        val levels = PhotoLevels().withCount(3)
        assertEquals(169, levels.withRange(170f..170f).low)
        assertEquals(86, levels.withRange(85f..85f).high)
        assertEquals(1, levels.withRange(1f..170f).low)
        assertEquals(255, levels.withRange(85f..255f).high)
        assertEquals(levels.copy(low = 1, high = 255), levels.withRange(1f..255f))
        assertEquals(levels.copy(high = 151), levels.withRange(85f..150.7f))
    }

    @Test fun countIsBoundedAndPreservesCustomThresholds() {
        val levels = PhotoLevels(split = 156, low = 60, high = 188).withCount(3)
        assertEquals(1, levels.withCount(0).count)
        assertEquals(16, levels.withCount(30).count)
        assertEquals(levels, levels.withCount(16).withCount(2).withCount(3))
    }
}
