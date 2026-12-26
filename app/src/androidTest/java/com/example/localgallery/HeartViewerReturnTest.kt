package com.example.localgallery

import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.example.localgallery.ui.theme.LocalGalleryTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HeartViewerReturnTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun changesInvalidateThePreview() {
        val albums: HeartAlbums = mapOf("样本" to emptyMap())
        val versions = mapOf("external_primary" to 10L)
        val state = HeartPreview(setOf("样本"), TrialModel.WD, albums, emptySet(), null, versions, HeartFeed())
        assertTrue(state.matches(albums, emptySet(), null, versions))
        assertFalse(state.matches(albums, setOf("new"), null, versions))
        assertFalse(state.matches(emptyMap(), emptySet(), null, versions))
        assertFalse(state.matches(albums, emptySet(), null, mapOf("external_primary" to 11L)))
        assertFalse(state.matches(albums, emptySet(), null, null))
        assertFalse(state.matches(albums, emptySet(), HeartRun(TrialModel.WD, HeartFeed(), "test-run"), versions))
    }

    @Test @SdkSuppress(minSdkVersion = 30)
    fun returnKeepsShuffledBatchAndScroll() {
        val gallery = GalleryViewModel()
        val context = rule.activity.applicationContext
        assumeTrue(HeartBackground.restore(context) == null)
        val versions = mediaGenerations(context)
        assumeTrue(versions != null)
        val photos = List(70) { MediaItem(Long.MAX_VALUE - it, "sample", "", 0, 1, "image/png", MediaType.IMAGE) }
        // The directory is intentionally empty. Any full preview rebuild would clear the grid.
        val preview = HeartPreview(setOf("样本"), HeartBackground.lastModel(context),
            gallery.categorizedImages, emptySet(), null, versions,
            HeartFeed(1, photos.size, 1, photos.size, photos = photos))
        val opened = mutableListOf<Pair<List<MediaItem>, Int>>()
        var first = true
        rule.setContent {
            LocalGalleryTheme {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "feed") {
                    composable("feed") {
                        val state = viewModel<HeartViewerState>()
                        if (first) {
                            state.pending = preview
                            first = false
                        }
                        HeartEntry(gallery, { batch, index ->
                            opened.add(batch to index)
                            nav.navigate("viewer")
                        }, {}) {}
                    }
                    composable("viewer") {
                        Button(onClick = { nav.popBackStack() }) { Text("退出大图") }
                    }
                }
            }
        }
        rule.onNodeWithText("换一批").performClick()
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(17)
        repeat(3) {
            rule.onAllNodesWithContentDescription("相似推荐照片")[1].assertIsDisplayed().performClick()
            rule.onNodeWithText("退出大图").performClick()
            rule.onNodeWithText("核对来源和缓存").assertDoesNotExist()
        }
        rule.runOnIdle {
            assertEquals(3, opened.size)
            assertTrue(opened.first().second >= 12)
            assertEquals(1, opened.distinct().size)
        }
        // Like the displayed item while the feed is disposed. Returning must invalidate
        // the synthetic snapshot and re-read the empty directory without starting a scan.
        rule.onAllNodesWithContentDescription("相似推荐照片")[1].performClick()
        rule.onNodeWithText("退出大图").assertIsDisplayed()
        rule.runOnIdle {
            val (batch, index) = opened.last()
            gallery.toggleFavorite(batch[index])
        }
        rule.onNodeWithText("退出大图").performClick()
        rule.waitForIdle()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithContentDescription("相似推荐照片").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText("核对来源和缓存").assertDoesNotExist()
        rule.onNodeWithText("开始扫描").assertExists()
    }
}
