package com.example.localgallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameTagParserTest {
    @Test
    fun extractsTagsFromRecognizedBooruFilename() {
        val tags = FilenameTagParser.extract(
            "Konachan.com - 409737 blonde_hair blush brown_eyes long_hair.png"
        )
        assertEquals(listOf("blonde_hair", "blush", "brown_eyes", "long_hair"), tags)
    }

    @Test
    fun leavesUnrecognizedFilenameUntouched() {
        assertTrue(FilenameTagParser.extract("my_sketch blonde_hair.png").isEmpty())
    }
}
