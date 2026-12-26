package com.example.localgallery

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.localgallery.ui.theme.LocalGalleryTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HeartFeedScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun wdLabelsNeedAnExplicitActionEvenWhileComparingDino() {
        var imports = 0
        rule.setContent {
            LocalGalleryTheme {
                HeartFeedScreen(HeartFeed(hearts = 4, candidates = 6, otherCached = 8),
                    mapOf("样本" to 6), setOf("样本"), TrialModel.DINO,
                    onSelect = {}, onModel = {}, onStart = { error("No scan") }, onPause = {},
                    onLegacy = {}, onToggleFavorite = {}, onOpenMedia = { _, _ -> }, onBack = {},
                    onImportTags = { imports++ })
            }
        }
        rule.runOnIdle { assertEquals(0, imports) }
        rule.onNodeWithText("补充 WD 标签").performClick()
        rule.runOnIdle { assertEquals(1, imports) }
    }

    @Test fun photoOverlayDisplaysAndTogglesBeyondFirstTwoTags() {
        val labels = listOf("春", "夏", "秋", "冬", "花", "风", "天空", "长发")
        var removed = ""
        rule.setContent {
            LocalGalleryTheme {
                PhotoTagOverlay(labels, labels, null, null, {}, { word, enabled ->
                    if (!enabled) removed = word
                }, {}, {})
            }
        }
        rule.onNodeWithText("秋").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals("秋", removed) }
    }

    @Test fun albumChoiceAndModelChangeRequireExplicitStart() {
        var starts = 0
        var chosen = emptySet<String>()
        rule.setContent {
            LocalGalleryTheme {
                var selected by remember { mutableStateOf(emptySet<String>()) }
                var model by remember { mutableStateOf(TrialModel.WD) }
                var running by remember { mutableStateOf(false) }
                var paused by remember { mutableStateOf(false) }
                HeartFeedScreen(HeartFeed(hearts = 24, candidates = if (selected.isEmpty()) 0 else 450,
                    readyHearts = if (model == TrialModel.DINO) 12 else 0,
                    otherCached = if (model == TrialModel.WD) 12 else 0,
                    running = running, paused = paused),
                    mapOf("测试甲" to 350, "测试乙" to 100, "不选" to 47), selected, model,
                    onSelect = { selected = it; chosen = it }, onModel = { model = it },
                    onStart = { starts++; running = true; paused = false },
                    onPause = { running = false; paused = true }, onLegacy = {},
                    onToggleFavorite = {}, onOpenMedia = { _, _ -> }, onBack = {})
            }
        }
        fun click(label: String) = rule.onNodeWithText(label).performClick()
        rule.onNodeWithText("开始扫描").assertIsNotEnabled()
        click("选择相册")
        rule.onNodeWithText("查找相册").performTextInput("测试")
        click("测试甲")
        click("测试乙")
        click("确定")
        rule.onNodeWithText("本批缓存  WD 0 / 474    DINOv2 12 / 474").assertExists()
        click("DINOv2")
        rule.onNodeWithText("本批缓存  WD 0 / 474    DINOv2 12 / 474").assertExists()
        rule.onNodeWithText("继续扫描").assertExists()
        click("WD")
        rule.runOnIdle {
            assertEquals(setOf("测试甲", "测试乙"), chosen)
            assertEquals(0, starts)
        }
        click("开始扫描")
        rule.onNodeWithText("选择相册").assertIsNotEnabled()
        click("暂停扫描")
        click("继续扫描")
        rule.runOnIdle { assertEquals(2, starts) }
    }
}
