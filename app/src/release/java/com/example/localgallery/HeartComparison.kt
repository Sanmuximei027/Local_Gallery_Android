package com.example.localgallery

import androidx.compose.runtime.Composable

internal const val ComparisonEntry = ""

@Suppress("UNUSED_PARAMETER")
internal suspend fun loadAddedWdTags(context: android.content.Context, items: List<MediaItem>): Map<Long, List<String>> =
    emptyMap()

@Composable
@Suppress("UNUSED_PARAMETER")
internal fun HeartEntry(
    gallery: GalleryViewModel,
    open: (List<MediaItem>, Int) -> Unit,
    back: () -> Unit,
    legacy: @Composable (() -> Unit) -> Unit
) = legacy(back)

@Composable
@Suppress("UNUSED_PARAMETER")
internal fun HeartComparison(
    eligiblePhotos: List<MediaItem>,
    favoriteUris: Set<String>,
    onToggleFavorite: (MediaItem) -> Unit,
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    onBack: () -> Unit
) = Unit
