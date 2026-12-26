package com.example.localgallery

object RandomFeedPaging {
    private const val BATCH_SIZE = 30
    private const val HEADER_ITEMS = 2

    fun nextCount(currentCount: Int, totalCount: Int, lastVisibleIndex: Int): Int {
        val current = currentCount.coerceIn(0, totalCount)
        return if (lastVisibleIndex >= current + HEADER_ITEMS && current < totalCount) {
            (current + BATCH_SIZE).coerceAtMost(totalCount)
        } else current
    }
}
