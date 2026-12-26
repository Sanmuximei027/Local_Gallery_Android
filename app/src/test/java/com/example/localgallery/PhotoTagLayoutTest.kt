package com.example.localgallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoTagLayoutTest {
    @Test fun assignmentsComeFirstAndTapsKeepTheirPlaces() {
        val assigned = listOf("手动", "former", "wd_hair", "wd_eyes", "wd_trees")
        val personal = listOf("personal", "another")
        val before = quickPhotoTagOrder(assigned, personal + "wd_hair", emptyMap())
        assertEquals(assigned + personal, before)
        val pinned = mapOf("wd_hair" to 2, "another" to 6)
        assertEquals(before, quickPhotoTagOrder(assigned - "wd_hair" + "another", listOf("personal"), pinned))
        val loaded = quickPhotoTagOrder(assigned + "wd_late", personal, pinned)
        assertTrue(loaded.indexOf("wd_late") < loaded.indexOf("personal"))
    }

    @Test fun availableHeightProtectsThePhotoAndUsesTheBottomMargin() {
        assertEquals(3, photoTagRowLimit(780, 0, 56, 48))
        assertEquals(4, photoTagRowLimit(780, 280, 56, 48))
        assertEquals(2, photoTagRowLimit(620, 10, 56, 48))
        assertEquals(1, photoTagRowLimit(360, 0, 56, 48))
        assertEquals(2, photoTagRowLimit(780, 0, 56, 62))
        assertEquals(4, photoTagRowLimit(1600, 700, 56, 48))
    }

    @Test fun tagWidthsFollowTheTextAndAllRowsRemainReachable() {
        fun rows(widths: Sequence<Int>, width: Int = 336) =
            photoTagRows(widths, width, gap = 6, minimum = 64, maximum = 216)
        assertEquals(listOf(listOf(64, 72, 85, 96)), rows(sequenceOf(43, 72, 85, 96)))
        assertEquals(List(6) { listOf(165, 165) }, rows(List(12) { 600 }.asSequence()))
        assertEquals(listOf(listOf(56)), rows(sequenceOf(92), width = 56))
        assertTrue(rows(emptySequence()).isEmpty())
        for (width in listOf(256, 296, 336, 388, 640, 996)) {
            val packed = rows(List(100) { 42 + (it * 53 % 250) }.asSequence(), width)
            assertTrue(packed.size > 4)
            assertTrue(packed.all { it.sum() + (it.size - 1) * 6 <= width })
            assertEquals(100, packed.sumOf { it.size })
        }
    }
}
