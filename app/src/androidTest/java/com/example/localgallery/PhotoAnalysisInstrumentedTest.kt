package com.example.localgallery

import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.AtomicFile
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import com.example.localgallery.ui.theme.LocalGalleryTheme
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PhotoAnalysisInstrumentedTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun levelsPreviewSeparatesAdjacentValuesAndRestoresOriginal() {
        val tones = listOf(84, 170, 255, 220, 232, 85, 127, 128, 169, 21, 0, 63, 64, 192, 191, 254) +
            List(16) { it * 16 + 8 }
        val photo = createFixture(figure = false, tones = tones)
        fun assertTones(expected: List<Int>) {
            val pixels = rule.onRoot().captureToImage().toPixelMap()
            val plane = checkNotNull(photoPlane(Size(pixels.width.toFloat(), pixels.height.toFloat()),
                Size(720f, 1080f), 1f, Offset.Zero, 0))
            expected.forEachIndexed { i, value ->
                val x = plane.toScreen(Offset((i + 0.5f) / tones.size * plane.photoSize.width, 0f)).x.roundToInt()
                val color = pixels[x, pixels.height / 2]
                for (channel in listOf(color.red, color.green, color.blue)) {
                    assertEquals("Input ${tones[i]} gave $color", value.toFloat(), channel * 255f, 2f)
                }
            }
        }
        try {
            prepareViewer(listOf(photo))
            click("打开测试照片")
            waitForPhoto()
            assertTones(tones)
            description("打开操作").performClick()
            val anchor = description("收起操作").fetchSemanticsNode().boundsInRoot
            val actions = listOf(description("图片信息"), description("黑白预览"),
                rule.onNodeWithText("色阶"), description("加入红心"))
            val centers = actions.map { it.fetchSemanticsNode().boundsInRoot.center }
            assertTrue(centers.all { abs(it.y - anchor.center.y) < 3f && it.x < anchor.left })
            assertTrue(centers.zipWithNext().all { (left, right) -> left.x < right.x })
            click("色阶")
            assertTones(tones.map { if (it >= 128) 255 else 0 })
            progress("二分阈值", 170f)
            assertTones(tones.map { if (it >= 170) 255 else 0 })
            click("黑白灰")
            assertTones(tones.map {
                when {
                    it < 85 -> 0
                    it < 170 -> 128
                    else -> 255
                }
            })
            description("增加色阶").performClick()
            rule.onNodeWithText("4 阶").assertIsDisplayed()
            description("减少色阶").performClick()
            rule.onNodeWithText("3 阶").assertIsDisplayed()
            for (count in listOf(1) + (4..16)) {
                progress("色阶数量", count.toFloat())
                rule.onNodeWithText("$count 阶").assertIsDisplayed()
                assertTones(tones.map { tone ->
                    if (count == 1) 128 else
                        (((tone + 0.5f) * count / 256).toInt() * 255f / (count - 1)).roundToInt()
                })
            }
            click("二分")
            assertTones(tones.map { if (it >= 170) 255 else 0 })
            description("重置当前阈值").performClick()
            assertTones(tones.map { if (it >= 128) 255 else 0 })
            click("原图")
            assertTones(tones)
            description("收起色阶").performClick()
            description("打开操作").assertIsDisplayed()
        } finally {
            rule.activity.contentResolver.delete(photo.contentUri, null, null)
        }
    }

    @Test
    fun canAnalyzeAFigureAndReopenTheMarkedPhoto() {
        val context = rule.activity
        val resolver = context.contentResolver
        val prefs = context.getSharedPreferences("photo_analysis", 0)
        val initialPrefs = prefs.all.toMap()
        val fixtures = mutableListOf<MediaItem>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val disk = PhotoAnalysisStore(context, scope)
        val realReference = InstrumentationRegistry.getArguments().getString("realReference") == "true"
        try {
            fixtures += createFixture(figure = true, realReference = realReference)
            fixtures += createFixture(figure = false)
            val key = fixtures.first().contentUri.toString()
            prefs.edit().putInt("color", BrushStyle().color).putFloat("width", BrushStyle().width)
                .putFloat("opacity", 1f).putInt("box_color", BoxDefaults().color)
                .putFloat("box_opacity", BoxDefaults().opacity).commit()
            prepareViewer(fixtures)
            click("打开测试照片")
            waitForPhoto()
            description("图片分析").performClick()
            testInk(disk, key)
            checkpoint("Fast strokes, color, brush settings, erase, undo, redo, hide and confirmed clear")

            val record = testDirectBoxes(disk, key, realReference)
            assertEquals(3, record.boxes.map { it.center }.distinct().size)
            assertEquals(3, record.boxes.map { it.dimensions }.distinct().size)
            assertInk(0.34f, 0.39f, expected = true)
            assertBoxVisible(true)
            more("方体外观")
            click("半透明实体")
            progress("透明度", 0.58f)
            description("收起方体外观").performClick()
            click("复制")
            awaitRecord(disk, key) { it.boxes.size == 4 && it.boxes.last().solid }
            click("删除")
            awaitRecord(disk, key) { it.boxes.size == 3 && it.boxes.last().opacity < 0.65f }
            more("隐藏方体")
            assertBoxVisible(false)
            assertInk(0.34f, 0.39f, expected = true)
            more("显示方体")
            assertBoxVisible(true)
            val dock = description("移动工具栏").fetchSemanticsNode().boundsInRoot.center
            val dockDelta = Offset(0f, -rule.activity.resources.displayMetrics.density * 57f)
            drag(dock, dock + dockDelta)
            val relocated = description("移动工具栏").fetchSemanticsNode().boundsInRoot.center
            assertTrue("The dock follows its drag grip", relocated.y < dock.y + dockDelta.y * 0.6f)
            drag(relocated, relocated - dockDelta)
            description("隐藏界面并观察分析").performClick()
            description("收起图片分析").assertDoesNotExist()
            assertBoxVisible(true)
            assertInk(0.34f, 0.39f, expected = true)
            rule.onRoot().performTouchInput { click(Offset(width * 0.82f, height * 0.65f)) }
            rule.waitUntil(timeoutMillis = 4000) {
                rule.onAllNodesWithContentDescription("收起图片分析").fetchSemanticsNodes().isNotEmpty()
            }
            description("收起图片分析").assertIsDisplayed()
            checkpoint("Three boxes, appearance, duplicate, delete, separate layers and one-tap observation")

            testViewport(disk, key)
            checkpoint("Pinch, one-finger pan, rotation and tool switching without extra ink")

            description("收起图片分析").performClick()
            swipeAt(0.84f, 0.5f, 0.17f, 0.5f)
            rule.onNodeWithText("2 / 2").assertIsDisplayed()
            assertInk(0.34f, 0.39f, expected = false)
            assertBoxVisible(false)
            swipeAt(0.17f, 0.5f, 0.84f, 0.5f)
            rule.onNodeWithText("1 / 2").assertIsDisplayed()
            assertInk(0.34f, 0.39f, expected = true)
            assertBoxVisible(true)
            description("返回").performClick()
            click("打开测试照片")
            rule.waitUntil(timeoutMillis = 6000) { hasInk(0.34f, 0.39f) }
            assertBoxVisible(true)
            checkpoint("Page isolation, normal browsing and analysis restored from disk after closing the viewer")
            description("打开操作").performClick()
            description("黑白预览").performClick()
            description("图片信息").performClick()
            rule.onNodeWithText("图片详细信息").assertIsDisplayed()
            checkpoint("Existing photo actions and photo information remain accessible")
        } finally {
            scope.cancel()
            fixtures.forEach {
                resolver.delete(it.contentUri, null, null)
                val key = it.contentUri.toString().toByteArray(Charsets.UTF_8)
                val hash = MessageDigest.getInstance("SHA-256").digest(key).joinToString("") { byte -> "%02x".format(byte) }
                AtomicFile(File(context.filesDir, "photo-analysis/$hash.json")).delete()
            }
            prefs.edit().apply {
                listOf("color", "width", "opacity", "box_color", "box_opacity", "box_width", "box_height", "box_depth").forEach { key ->
                    when (val value = initialPrefs[key]) {
                        is Int -> putInt(key, value)
                        is Float -> putFloat(key, value)
                        else -> remove(key)
                    }
                }
            }.commit()
        }
    }

    private fun testInk(disk: PhotoAnalysisStore, key: String) {
        rule.onRoot().performTouchInput {
            down(Offset(width * 0.17f, height * 0.44f))
            moveTo(Offset(width * 0.24f, height * 0.47f), delayMillis = 20L)
            moveTo(Offset(width * 0.30f, height * 0.45f), delayMillis = 20L)
            moveTo(Offset(width * 0.36f, height * 0.49f), delayMillis = 20L)
            up()
        }
        assertInk(0.24f, 0.47f, expected = true)
        assertInk(0.30f, 0.45f, expected = true)
        click("撤销")
        swipeAt(0.19f, 0.39f, 0.46f, 0.39f, 105L)
        for (x in listOf(0.21f, 0.25f, 0.30f, 0.34f, 0.40f, 0.44f)) assertInk(x, 0.39f, expected = true)
        more("画笔设置")
        description("红色").performClick()
        progress("粗细", 9f)
        progress("透明度", 0.83f)
        description("收起画笔设置").performClick()
        swipeAt(0.23f, 0.53f, 0.41f, 0.53f, 125L)
        assertTrue(hasInk(0.33f, 0.53f, red = true))
        val firstStrokes = awaitRecord(disk, key) { it.ink.size == 2 }.ink
        assertTrue(firstStrokes.first().style.color != firstStrokes.last().style.color)
        assertTrue(abs(disk.brush().width - 0.009f) < 0.001f)
        assertTrue(abs(disk.brush().opacity - 0.83f) < 0.02f)

        more("擦除")
        swipeAt(0.34f, 0.37f, 0.34f, 0.42f)
        assertInk(0.34f, 0.39f, expected = false)
        assertInk(0.25f, 0.39f, expected = true)
        click("撤销")
        assertInk(0.34f, 0.39f, expected = true)
        click("重做")
        assertInk(0.34f, 0.39f, expected = false)
        click("撤销")
        more("隐藏笔迹")
        assertInk(0.34f, 0.39f, expected = false)
        more("显示笔迹")
        assertInk(0.34f, 0.39f, expected = true)
        more("清空笔迹")
        rule.onNodeWithText("清空当前图片的笔迹？").assertIsDisplayed()
        click("取消")
        assertInk(0.34f, 0.39f, expected = true)
        more("清空笔迹")
        click("确认清空")
        assertInk(0.34f, 0.39f, expected = false)
        click("撤销")
        assertInk(0.34f, 0.39f, expected = true)
    }

    private fun testDirectBoxes(disk: PhotoAnalysisStore, key: String, realReference: Boolean): PhotoAnalysisDocument {
        val plane = currentPlane()
        val density = rule.activity.resources.displayMetrics.density
        val targets = if (realReference) listOf(
            Rect(0.42f, 0.06f, 0.58f, 0.205f), Rect(0.31f, 0.23f, 0.68f, 0.41f), Rect(0.30f, 0.47f, 0.64f, 0.58f)
        ) else listOf(
            Rect(0.50f, 0.18f, 0.67f, 0.30f), Rect(0.44f, 0.33f, 0.72f, 0.49f), Rect(0.44f, 0.56f, 0.68f, 0.69f)
        )
        fun screen(point: Offset) = plane.toScreen(Offset(point.x * plane.photoSize.width, point.y * plane.photoSize.height))
        for (target in targets) {
            click("添加方体")
            drag(screen(target.topLeft), screen(target.bottomRight))
        }
        val created = awaitRecord(disk, key) { it.boxes.size == 3 }.boxes
        for ((box, target) in created.zip(targets)) {
            val expected = plane.toPhoto(screen(target.center))
            assertEquals(expected.x, box.center.x, 0.012f)
            assertEquals(expected.y, box.center.y, 0.012f)
        }
        checkpoint("Three body regions boxed with six gestures and no transform-mode switching")

        val headId = created[0].id
        fun head(predicate: (PhotoBox) -> Boolean) = awaitRecord(disk, key) {
            it.boxes.any { box -> box.id == headId && predicate(box) }
        }.boxes.first { it.id == headId }
        fun controls(box: PhotoBox) = BoxControls(ProjectedBox(box), plane, density)
        fun boxCenter(box: PhotoBox) = plane.toScreen(Offset(box.center.x, box.center.y))
        val headStart = boxCenter(created[0])
        drag(headStart, headStart + Offset(15f * density, 3f * density))
        val moved = head { it.center != created[0].center }
        val corner = controls(moved).grips[2].position
        drag(corner, corner + Offset(14f * density, 14f * density))
        val scaled = head { it.dimensions.x > moved.dimensions.x }
        assertEquals(moved.dimensions.x / moved.dimensions.y, scaled.dimensions.x / scaled.dimensions.y, 0.001f)
        val widthGrip = controls(scaled).grips.first { it.type == BoxGripType.Width && it.sign > 0 }.position
        drag(widthGrip, widthGrip + Offset(16f * density, 0f))
        val wider = head { it.dimensions.x > scaled.dimensions.x }
        assertEquals(scaled.dimensions.y, wider.dimensions.y, 0.001f)
        val heightGrip = controls(wider).grips.first { it.type == BoxGripType.Height && it.sign > 0 }.position
        drag(heightGrip, heightGrip + Offset(0f, 15f * density))
        val taller = head { it.dimensions.y > wider.dimensions.y }
        assertEquals(wider.dimensions.x, taller.dimensions.x, 0.001f)
        val roll = controls(taller).grips.last().position
        val center = boxCenter(taller)
        drag(roll, center + (roll - center).rotateBy(22f))
        val rolled = head { abs(it.screenRoll) > 15f }
        assertEquals(taller.spatialOrientation(), rolled.spatialOrientation())
        click("撤销")
        head { it == taller }
        click("重做")
        head { it == rolled }
        click("厚度")
        progress("厚度", 0.17f)
        val thick = head { abs(it.dimensions.z - 0.17f) < 0.002f }
        assertEquals(rolled.dimensions.x, thick.dimensions.x, 0.001f)
        assertEquals(rolled.dimensions.y, thick.dimensions.y, 0.001f)
        description("收起方体厚度").performClick()
        checkpoint("On-photo move, four-corner proportional resize, both edge dimensions, roll, depth and single-step undo")

        for ((index, box) in created.drop(1).withIndex()) {
            rule.onRoot().performTouchInput { click(boxCenter(box)) }
            click("轨迹球")
            val previous = awaitRecord(disk, key) { it.boxes.size == 3 }
            val ball = description("空间旋转轨迹球").fetchSemanticsNode().boundsInRoot
            checkpoint("Arcball for ${box.id} at $ball")
            val direction = if (index == 0) Offset(ball.width * 0.31f, ball.height * 0.12f)
                else Offset(-ball.width * 0.09f, ball.height * 0.34f)
            drag(ball.center, ball.center + direction)
            val updated = awaitRecord(disk, key) { it.boxes.map(PhotoBox::orientation) != previous.boxes.map(PhotoBox::orientation) }
            val changed = updated.boxes.zip(previous.boxes).single { (after, before) -> after.orientation != before.orientation }
            assertEquals("Arcball target", box.id, changed.first.id)
            description("收起轨迹球").performClick()
        }
        click("添加方体")
        click("取消拖框")
        val result = awaitRecord(disk, key) { it.boxes.size == 3 }
        assertTrue(result.boxes[1].orientation != result.boxes[2].orientation)
        assertEquals(thick, result.boxes.first())
        rule.onRoot().performTouchInput { click(screen(Offset(0.9f, 0.3f))) }
        rule.onNodeWithText("复制").assertDoesNotExist()
        rule.onRoot().performTouchInput { click(boxCenter(result.boxes.last())) }
        checkpoint("Independent chest and pelvis arcball rotations, cancellation preserves all three boxes")
        return result
    }

    private fun testViewport(disk: PhotoAnalysisStore, key: String) {
        val original = awaitRecord(disk, key) { it.ink.size == 2 && it.boxes.size == 3 && it.boxesVisible }
        rule.onRoot().performTouchInput {
            val near = Offset(width * 0.14f, 0f)
            val far = near * 2f
            pinch(center - near, center - far, center + near, center + far, 380L)
            pinch(center - far, center - near, center + far, center + near, 380L)
        }
        assertInk(0.34f, 0.39f, expected = true)
        assertEquals(original, runBlocking { disk.load(key) })
        click("画笔")
        rule.onRoot().performTouchInput {
            val near = Offset(width * 0.14f, 0f)
            val far = near * 2f
            pinch(center - near, center - far, center + near, center + far, 450L)
        }
        assertInk(0.18f, 0.28f, expected = true, tolerance = 18)
        assertBoxVisible(true)
        more("浏览")
        swipeAt(0.35f, 0.38f, 0.35f, 0.48f)
        assertInk(0.18f, 0.37f, expected = true, tolerance = 39)
        rule.onRoot().performTouchInput { doubleClick(center) }
        assertInk(0.34f, 0.39f, expected = true)
        val before = awaitRecord(disk, key) { it.ink.size == 2 && it.boxes.size == 3 }

        val screenshot = rule.onRoot().captureToImage()
        val viewport = Size(screenshot.width.toFloat(), screenshot.height.toFloat())
        val source = Size(720f, 1080f)
        val plane = checkNotNull(photoPlane(viewport, source, 1f, Offset.Zero, 0))
        val markPosition = plane.toPhoto(Offset(viewport.width * 0.34f, viewport.height * 0.39f))
        val quarterTurn = checkNotNull(photoPlane(viewport, source, 1f, Offset.Zero, 90))
        val head = before.boxes.first()
        val corners = head.projectVertices()
        val headEdgeMidpoint = (corners[0].point + corners[1].point) / 2f
        assertBoxEdge(plane.toScreen(headEdgeMidpoint))
        more("旋转照片")
        val rotated = quarterTurn.toScreen(markPosition)
        assertInk(rotated.x / viewport.width, rotated.y / viewport.height, expected = true, tolerance = 15)
        assertBoxEdge(quarterTurn.toScreen(headEdgeMidpoint))
        awaitRecord(disk, key) { it.rotation == 90 }
        repeat(3) { more("旋转照片") }
        val after = awaitRecord(disk, key) { it.rotation == 0 }
        assertEquals(before.ink, after.ink)
        assertEquals(before.boxes, after.boxes)
        assertInk(0.34f, 0.39f, expected = true)
    }

    private fun prepareViewer(fixtures: List<MediaItem>) {
        rule.runOnUiThread {
            rule.activity.enableEdgeToEdge()
            rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            Coil.setImageLoader(ImageLoader.Builder(rule.activity).allowHardware(false).build())
        }
        rule.setContent {
            LocalGalleryTheme {
                val navController = rememberNavController()
                NavHost(navController, startDestination = "fixtures") {
                    composable("fixtures") {
                        Button(onClick = { navController.navigate("viewer-test") }) { Text("打开测试照片") }
                    }
                    composable("viewer-test") {
                        val model = remember { GalleryViewModel().apply { openPager(fixtures, 0, fixtures.first().id) } }
                        FullScreenPagerScreen(model, navController)
                    }
                }
            }
        }
    }

    private fun createFixture(figure: Boolean, realReference: Boolean = false, tones: List<Int> = emptyList()): MediaItem {
        val name = "AnalysisTest-${UUID.randomUUID()}.png"
        val resolver = rule.activity.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }))
        try {
            val bitmap = Bitmap.createBitmap(720, 1080, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(if (figure) 0xFFF0EDE8.toInt() else 0xFFE0E2EA.toInt())
                tones.forEachIndexed { i, tone ->
                    val width = bitmap.width.toFloat() / tones.size
                    val paint = Paint().apply { color = android.graphics.Color.rgb(tone, tone, tone) }
                    Canvas(bitmap).drawRect(width * i, 0f, width * (i + 1), bitmap.height.toFloat(), paint)
                }
                if (figure && realReference) {
                    // NASA KSC-JohnGlenn-0005, via Wikimedia Commons. The runner supplies the public photo.
                    val file = InstrumentationRegistry.getInstrumentation().uiAutomation
                        .executeShellCommand("cat /data/local/tmp/localgallery-box-reference.jpg")
                    val reference = ParcelFileDescriptor.AutoCloseInputStream(file).use {
                        checkNotNull(BitmapFactory.decodeStream(it)) { "The requested NASA test fixture is missing" }
                    }
                    try {
                        Canvas(bitmap).drawBitmap(reference, android.graphics.Rect(149, 140, 582, 790),
                            android.graphics.Rect(0, 0, 720, 1080), Paint(Paint.FILTER_BITMAP_FLAG))
                    } finally {
                        reference.recycle()
                    }
                } else if (figure) {
                    val canvas = Canvas(bitmap)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFF4B4743.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = 6f
                        strokeCap = Paint.Cap.ROUND
                    }
                    canvas.drawOval(364f, 198f, 477f, 326f, paint)
                    canvas.drawLine(425f, 326f, 429f, 365f, paint)
                    canvas.drawOval(323f, 356f, 511f, 535f, paint)
                    canvas.drawLine(440f, 507f, 406f, 646f, paint)
                    canvas.drawOval(326f, 608f, 488f, 742f, paint)
                    canvas.drawLine(331f, 388f, 247f, 596f, paint)
                    canvas.drawLine(510f, 405f, 555f, 588f, paint)
                    canvas.drawLine(363f, 725f, 313f, 974f, paint)
                    canvas.drawLine(458f, 726f, 502f, 976f, paint)
                }
                checkNotNull(resolver.openOutputStream(uri)).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
        } catch (error: Throwable) {
            resolver.delete(uri, null, null)
            throw error
        }
        return MediaItem(ContentUris.parseId(uri), name, name, 0, 0, "image/png", MediaType.IMAGE)
    }

    private fun description(label: String) = rule.onNodeWithContentDescription(label)
    private fun click(label: String) = rule.onNodeWithText(label).performClick()

    private fun more(label: String) {
        click("更多")
        click(label)
    }

    private fun currentPlane(): PhotoPlane {
        val image = rule.onRoot().captureToImage()
        return checkNotNull(photoPlane(Size(image.width.toFloat(), image.height.toFloat()),
            Size(720f, 1080f), 1f, Offset.Zero, 0))
    }

    private fun drag(start: Offset, end: Offset) {
        rule.onRoot().performTouchInput { swipe(start, end, 400L) }
    }

    private fun progress(label: String, value: Float) {
        description(label).performSemanticsAction(SemanticsActions.SetProgress) { action -> assertTrue(action(value)) }
    }

    private fun swipeAt(x: Float, y: Float, endX: Float, endY: Float, duration: Long = 380L) {
        rule.onRoot().performTouchInput {
            swipe(Offset(width * x, height * y), Offset(width * endX, height * endY), duration)
        }
    }

    private fun waitForPhoto() {
        rule.waitUntil(timeoutMillis = 8000) {
            val pixels = rule.onRoot().captureToImage().toPixelMap()
            val color = pixels[pixels.width / 8, pixels.height / 2]
            color.red > 0.48f && color.green > 0.48f && color.blue > 0.48f
        }
    }

    private fun hasInk(x: Float, y: Float, red: Boolean = false, tolerance: Int = 9): Boolean {
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val px = (pixels.width * x).roundToInt()
        val py = (pixels.height * y).roundToInt()
        return (py - tolerance..py + tolerance).any {
            val color = pixels[px, it.coerceIn(0, pixels.height - 1)]
            if (red) color.red > 0.83f && color.green < 0.58f && color.blue < 0.58f
            else color.red < 0.58f && color.green > 0.72f && color.blue > 0.86f
        }
    }

    private fun assertInk(x: Float, y: Float, expected: Boolean, tolerance: Int = 9) {
        assertEquals("Cyan ink near ($x, $y)", expected, hasInk(x, y, tolerance = tolerance))
    }

    private fun assertBoxVisible(expected: Boolean) {
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val present = (pixels.height / 5..pixels.height * 2 / 3 step 2).any { y ->
            (pixels.width / 4..pixels.width * 4 / 5 step 2).any { x -> amber(pixels[x, y]) }
        }
        assertEquals("Box edges", expected, present)
    }

    private fun assertBoxEdge(point: Offset) {
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val x = point.x.roundToInt()
        val y = point.y.roundToInt()
        assertTrue("Projected box edge near $point", (y - 5..y + 5).any { py ->
            (x - 5..x + 5).any { px -> amber(pixels[px, py]) }
        })
    }

    private fun amber(color: Color) =
        color.red > 0.93f && color.green in 0.68f..0.84f && color.blue in 0.25f..0.59f

    private fun awaitRecord(
        disk: PhotoAnalysisStore,
        key: String,
        matches: (PhotoAnalysisDocument) -> Boolean
    ): PhotoAnalysisDocument {
        var document = PhotoAnalysisDocument()
        try {
            rule.waitUntil(timeoutMillis = 8000) {
                document = runBlocking { disk.load(key) }
                matches(document)
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError("Analysis snapshot did not match. Ink count ${document.ink.size}; boxes ${document.boxes}", error)
        }
        return document
    }

    private fun checkpoint(description: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply {
            putString("photo_analysis_check", description)
        })
    }
}
