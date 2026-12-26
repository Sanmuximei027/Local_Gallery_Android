package com.example.localgallery

/**
 * Extracts candidate booru tags only from recognized filename patterns.
 * The original filename is never changed; unknown naming formats return no tags.
 */
object FilenameTagParser {
    private val booruFilename = Regex(
        "^(?:Konachan(?:\\.com|\\.net)?|Yande\\.re|Danbooru(?:\\.donmai\\.us)?|Gelbooru(?:\\.com)?)\\s+-\\s+\\d+\\s+(.+)\\.[^.]+$",
        RegexOption.IGNORE_CASE
    )
    private val token = Regex("[a-z0-9_]{2,64}")

    fun extract(filename: String): List<String> {
        val body = booruFilename.matchEntire(filename.trim())?.groupValues?.get(1) ?: return emptyList()
        return body.split(Regex("\\s+"))
            .map { it.lowercase() }
            .filter { token.matches(it) && it.any(Char::isLetter) }
            .distinct()
    }
}
