package com.example.localgallery

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.UUID
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.localgallery.ui.theme.LocalGalleryTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoTagScrollTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun newlySavedTagIsFirstInRecentAndSearchableAfterReload() {
        val context = rule.activity.applicationContext
        val dao = AppDatabase.getDatabase(context).photoTagDao()
        val photo = MediaItem(Long.MAX_VALUE, "sample.png", "fixture-${UUID.randomUUID()}", 0, 1,
            "image/png", MediaType.IMAGE)
        val tag = "光影_${UUID.randomUUID().toString().take(8)}"
        val displayed = tag.replace('_', ' ')
        var selection by mutableStateOf<String?>(null)
        var query by mutableStateOf("")
        try {
            rule.runOnUiThread {
                val writer = ViewModelProvider(rule.activity)["writer", GalleryViewModel::class.java]
                assertTrue(writer.setPhotoTag(context, photo, tag, true))
            }
            runBlocking { withTimeout(5000) { dao.recentAdditions().first { tag in it } } }
            // Recreate the hub from persisted data, not the writer's in-memory edits.
            val hub = rule.runOnUiThread {
                ViewModelProvider(rule.activity)["reader", GalleryViewModel::class.java].apply { loadSettings(context) }
            }
            rule.waitUntil(5000) { hub.recentPhotoTags.firstOrNull() == tag && tag in hub.tagsFor(photo) }
            val counts = (1..150).associate { "${tag}_$it" to 3 } + (tag to 1)
            val catalog = PhotoTagCatalog(counts)
            rule.setContent {
                LocalGalleryTheme {
                    HubTagScreen(listOf(photo), catalog, hub.recentPhotoTags, mapOf(photo.path to hub.tagsFor(photo)),
                        query, selection, { selection = it }, false, VideoPreviewMode.OFF, 0f, emptySet(), {}, { _, _ -> })
                }
            }
            rule.onNodeWithText("最近添加").assertIsDisplayed()
            rule.onNodeWithText(displayed).assertIsDisplayed().performClick()
            rule.onNodeWithContentDescription(photo.name).assertIsDisplayed()
            rule.onNodeWithContentDescription("返回标签").performClick()
            rule.runOnIdle { query = displayed }
            rule.onNodeWithText("151 个").assertIsDisplayed()
            rule.onNodeWithText(displayed).assertIsDisplayed().performClick()
            rule.runOnIdle { assertEquals(tag, selection) }
        } finally {
            runBlocking { dao.delete(photo.path, tag) }
        }
    }

    @Test fun inlineInputCreatesOrReusesTagsWithoutOpeningManager() {
        val added = mutableListOf<String>()
        rule.setContent {
            LocalGalleryTheme {
                Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
                    PhotoTagOverlay(emptyList(), emptyList(), null, null, {}, { tag, _ -> added.add(tag) },
                        {}, { error("Unexpected manager") }, suggestions = { listOf("blue_hair", "blue_eyes") })
                }
            }
        }
        val add = rule.onNodeWithContentDescription("输入新标签")
        val editor = rule.onNodeWithContentDescription("标签名称")
        add.performClick()
        editor.assertIsFocused().performTextInput("blue h")
        val suggestion = rule.onNodeWithText("＋ blue hair").assertIsDisplayed()
        assertTrue(suggestion.fetchSemanticsNode().boundsInRoot.bottom <= editor.fetchSemanticsNode().boundsInRoot.top)
        suggestion.performClick()
        editor.assertDoesNotExist()
        add.performClick()
        editor.performTextInput("光影")
        editor.performImeAction()
        add.performClick()
        editor.performTextInput("取消")
        rule.onNodeWithContentDescription("取消输入").performClick()
        rule.runOnIdle { assertEquals(listOf("blue_hair", "光影"), added) }
    }

    @Test fun scrollsInsideBubbleAreaAndOnlyDismissesOnNewPullAtTop() {
        val labels = (1..80).map { "测试标签$it" }
        var dismissed = false
        var removed = ""
        rule.setContent {
            LocalGalleryTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    PhotoTagOverlay(
                        assigned = labels, quickTags = labels, photoBottomPx = null, undoTag = null,
                        onDismiss = { dismissed = true },
                        onToggle = { tag, enabled -> if (!enabled) removed = tag },
                        onUndo = {}, onManage = {}, modifier = Modifier.width(304.dp)
                    )
                }
            }
        }
        val viewport = rule.onNodeWithTag("photo-tag-viewport")
        val toolbar = rule.onNodeWithContentDescription("收起标签")
        val area = viewport.fetchSemanticsNode().boundsInRoot
        val button = toolbar.fetchSemanticsNode().boundsInRoot
        val first = rule.onNodeWithText(labels.first())
        val last = rule.onNodeWithText(labels.last())
        first.assertIsDisplayed()
        last.assertIsNotDisplayed()
        viewport.performTouchInput { swipeUp() }
        first.assertIsNotDisplayed()
        rule.runOnIdle {
            assertFalse(dismissed)
            assertEquals("", removed)
        }

        viewport.performScrollToNode(hasText(labels.last()))
        last.assertIsDisplayed()
        assertEquals(area, viewport.fetchSemanticsNode().boundsInRoot)
        assertEquals(button, toolbar.fetchSemanticsNode().boundsInRoot)
        val bounds = last.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.top >= area.top && bounds.bottom <= area.bottom)
        last.performClick()
        rule.runOnIdle { assertEquals(labels.last(), removed) }

        // Start one row down. The first downward gesture must stop at the top.
        viewport.performScrollToIndex(1)
        viewport.performTouchInput { swipeDown() }
        first.assertIsDisplayed()
        rule.runOnIdle { assertFalse(dismissed) }
        viewport.performTouchInput { swipeDown() }
        rule.runOnIdle { assertTrue(dismissed) }
    }
}
