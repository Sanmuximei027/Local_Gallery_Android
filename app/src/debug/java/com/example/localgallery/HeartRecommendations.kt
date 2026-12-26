package com.example.localgallery

import kotlin.random.Random

internal const val HeartPageSize = 30

// Only retain IDs in memory. A full-screen viewer can restore its current batch
// independently of this history, even if the underlying ranking has changed.
internal class HeartRecommendations(private val random: Random = Random.Default) {
    private val recent = linkedSetOf<Long>()

    fun draw(ranked: List<MediaItem>, keep: LongArray = longArrayOf()): List<MediaItem> {
        val pinned = keep.toSet()
        val retained = mutableMapOf<Long, MediaItem>()
        val fresh = linkedMapOf<Long, MediaItem>()
        val repeats = mutableMapOf<Long, MediaItem>()
        // Draw from up to four pages of the strongest unseen matches, never from the raw album.
        val window = HeartPageSize * 4
        for (item in ranked) {
            when (item.id) {
                in pinned -> retained[item.id] = item
                in recent -> repeats[item.id] = item
                else -> if (fresh.size < window) fresh[item.id] = item
            }
            if (retained.size == pinned.size && (retained.size == HeartPageSize || fresh.size == window)) break
        }
        val page = pinned.mapNotNull { retained[it] }.toMutableList()
        if (page.size == HeartPageSize) return page
        page += fresh.values.shuffled(random).take(HeartPageSize - page.size)
        if (page.size < HeartPageSize) {
            // Reuse only as many photos as needed, starting with the least recent.
            val refill = recent.asSequence().mapNotNull { repeats[it] }.take(HeartPageSize - page.size).toList()
            page += refill.shuffled(random)
            if (page.size > 1 && page == refill) page.add(page.removeAt(0))
        }
        return page
    }

    fun record(page: List<MediaItem>) {
        for (item in page) {
            recent.remove(item.id)
            recent.add(item.id)
        }
        while (recent.size > 4096) recent.remove(recent.first())
    }

    companion object {
        private val wd = HeartRecommendations()
        private val dino = HeartRecommendations()
        fun forModel(model: TrialModel) = if (model == TrialModel.DINO) dino else wd
    }
}
