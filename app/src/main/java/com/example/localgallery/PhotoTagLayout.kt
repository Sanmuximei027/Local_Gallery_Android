package com.example.localgallery

// Keep a tapped bubble under the user's finger while letting new assignments arrive.
internal fun quickPhotoTagOrder(
    assigned: List<String>, personal: List<String>, pinned: Map<String, Int>
): List<String> {
    val order = (assigned + personal).distinct().filterNotTo(mutableListOf()) { it in pinned }
    for ((tag, position) in pinned.entries.sortedBy { it.value }) {
        order.add(position.coerceIn(0, order.size), tag)
    }
    return order
}

// Dimensions here and in the packing pass are in pixels, including system font scaling.
internal fun photoTagRowLimit(height: Int, clearBottom: Int, footer: Int, rowHeight: Int): Int {
    val budget = maxOf((height * 0.30f).toInt(), clearBottom.coerceAtMost(height / 3))
    return ((budget - footer) / rowHeight).coerceIn(1, 4)
}

internal fun photoTagRows(
    requestedWidths: Sequence<Int>, width: Int, gap: Int, minimum: Int, maximum: Int
): List<List<Int>> {
    if (width <= 0) return emptyList()
    // Reserve room for a second long tag on phones. A single narrow window may only fit one.
    val cap = if (width >= minimum * 2 + gap) minOf(maximum, (width - gap) / 2) else width
    val rows = mutableListOf<MutableList<Int>>()
    var occupied = 0
    for (requested in requestedWidths) {
        val size = requested.coerceIn(minOf(minimum, cap), cap)
        if (rows.isEmpty() || occupied + gap + size > width) {
            rows.add(mutableListOf())
            occupied = 0
        }
        if (occupied > 0) occupied += gap
        rows.last().add(size)
        occupied += size
    }
    return rows
}
