package com.example.localgallery

/** Keeps detected filename tags separate from the user's additions and removals. */
object PhotoTagIndex {
    private val allowed = Regex("[\\p{L}\\p{N}_ -]{1,40}")
    private val whitespace = Regex("\\s+")
    private val separators = Regex("[\\s_]+")

    internal fun searchKey(tag: String) = tag.lowercase().replace(separators, " ").trim()

    fun normalize(raw: String): String? {
        val value = raw.trim().replace(whitespace, " ").lowercase()
        return value.takeIf { it.isNotEmpty() && allowed.matches(it) && it.any(Char::isLetter) }
    }

    fun tagsFor(
        filename: String, overrides: Map<String, Boolean>, detected: List<String> = emptyList()
    ): Set<String> = buildSet {
        // Show personal tags first, then filename tags and WD results in confidence order.
        overrides.forEach { (tag, enabled) -> if (enabled) add(tag) }
        addAll(FilenameTagParser.extract(filename))
        addAll(detected)
        overrides.forEach { (tag, enabled) -> if (!enabled) remove(tag) }
    }
}

// Build once per gallery update. Keep distinct storage keys even when two
// labels look the same, since each can refer to a different set of photos.
internal class PhotoTagCatalog(val counts: Map<String, Int>) {
    val popular = counts.entries.sortedByDescending { it.value }.map { it.key }
    private val labels = popular.map(PhotoTagIndex::searchKey)

    fun matches(input: String): List<String> {
        val query = PhotoTagIndex.searchKey(input)
        if (query.isEmpty()) return popular
        val exact = mutableListOf<String>()
        val prefixes = mutableListOf<String>()
        val others = mutableListOf<String>()
        labels.forEachIndexed { index, label ->
            when {
                label == query -> exact.add(popular[index])
                label.startsWith(query) -> prefixes.add(popular[index])
                query in label -> others.add(popular[index])
            }
        }
        return exact + prefixes + others
    }
}

// The viewer displays underscores as spaces. Match that spelling but save the original key.
internal class PhotoTagSearch(assigned: List<String>, candidates: List<String>) {
    private fun key(tag: String) = PhotoTagIndex.searchKey(tag)
    private val selected = assigned.mapTo(hashSetOf(), ::key)
    private val tags = buildMap {
        for (candidate in candidates) {
            val name = PhotoTagIndex.normalize(candidate) ?: continue
            val label = key(name)
            if (label !in selected && label !in this) put(label, name)
        }
    }

    fun resolve(input: String): String? {
        val name = PhotoTagIndex.normalize(input) ?: return null
        val key = key(name)
        return if (key in selected) null else tags[key] ?: name
    }

    fun matches(input: String, limit: Int = 12): List<String> {
        val query = key(input)
        if (query.isBlank() || limit <= 0) return emptyList()
        // Preserve personal/frequency order within each group.
        val result = mutableListOf<String>()
        tags[query]?.let(result::add)
        val partial = mutableListOf<String>()
        for ((label, tag) in tags) {
            if (result.size >= limit) break
            if (label == query) continue
            if (label.startsWith(query)) result.add(tag)
            else if (partial.size < limit && query in label) partial.add(tag)
        }
        return result + partial.take(limit - result.size)
    }
}
