package com.example.localgallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoTagIndexTest {
    @Test fun catalogNeverTruncatesRareTagsOrTheirSearchResults() {
        val counts = (1..150).associate { "光影练习$it" to 2 } + ("光影" to 1)
        val catalog = PhotoTagCatalog(counts)
        val all = catalog.matches("")
        assertEquals(151, all.size)
        assertEquals("光影", all.last())
        val matches = catalog.matches("光影")
        assertEquals(151, matches.size)
        assertEquals("光影", matches.first())
        assertEquals(counts.keys, matches.toSet())
    }

    @Test fun catalogMatchesDisplayedSpellingWithoutChangingStoredKeys() {
        val counts = mapOf("pale_blue_sky" to 50, "blue sky" to 2, "blue_sky_light" to 20)
        assertEquals(listOf("blue sky", "blue_sky_light", "pale_blue_sky"),
            PhotoTagCatalog(counts).matches(" BLUE__sky "))
        assertEquals(emptyList<String>(), PhotoTagCatalog(counts).matches("forest"))
    }

    @Test fun suggestionOrderPrefersExactThenPrefixThenSubstring() {
        val search = PhotoTagSearch(listOf("花束"), listOf("樱花", "花束", "花朵", "花", "花园", "花朵"))
        assertEquals(listOf("花", "花朵", "花园", "樱花"), search.matches(" 花 "))
        assertEquals(listOf("花", "花朵"), search.matches("花", limit = 2))
        assertEquals(emptyList<String>(), search.matches(" "))
        assertNull(search.resolve("花束"))
        assertEquals("山间", search.resolve(" 山间 "))
    }

    @Test fun visibleSpellingReusesExistingTagAndNeverDuplicatesAssignedOne() {
        val search = PhotoTagSearch(listOf("blue_eyes"), listOf("blue_hair", "blue hair", "blue eyes"))
        assertEquals(listOf("blue_hair"), search.matches("BLUE  h"))
        assertEquals("blue_hair", search.resolve("Blue hair"))
        assertNull(search.resolve("blue eyes"))
        assertNull(search.resolve("..."))
    }

    @Test
    fun personalTagsAndRemovalsOverrideAutomaticSources() {
        val file = "Konachan.com - 409737 blonde_hair blush.png"
        val wd = listOf("solo", "blush", "blue_eyes", "ribbon")
        val edits = mapOf("收藏" to true, "blush" to false, "blue_eyes" to false, "solo" to true)
        assertEquals(listOf("收藏", "solo", "blonde_hair", "ribbon"),
            PhotoTagIndex.tagsFor(file, edits, wd).toList())
        assertEquals(listOf("收藏", "solo", "blonde_hair", "ribbon"),
            PhotoTagIndex.tagsFor(file, edits, wd + "blue_eyes").toList())
    }

    @Test
    fun filenameCandidatesAndUserDecisionsAreCombined() {
        val filename = "Konachan.com - 409737 blonde_hair blush.png"
        assertEquals(setOf("blonde_hair", "blush"), PhotoTagIndex.tagsFor(filename, emptyMap()))
        assertEquals(setOf("blonde_hair", "光影"), PhotoTagIndex.tagsFor(
            filename, mapOf("blush" to false, "光影" to true)
        ))
    }

    @Test
    fun manualTagValidationKeepsNamesShortAndSafe() {
        assertEquals("角色 设计", PhotoTagIndex.normalize(" 角色   设计 "))
        assertNull(PhotoTagIndex.normalize("../../photo"))
        assertNull(PhotoTagIndex.normalize("a".repeat(41)))
    }
}
