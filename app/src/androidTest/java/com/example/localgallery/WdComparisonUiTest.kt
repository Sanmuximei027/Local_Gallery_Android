package com.example.localgallery

import android.app.Application
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.example.localgallery.ui.theme.LocalGalleryTheme
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class WdComparisonUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // Keep pending rows private. Use the normal MediaStore query when visible.
    // Some providers hide them or defer size metadata until publication.
    private fun fixtureApp(app: Application, uris: List<Uri>): Application {
        val source = app.contentResolver
        val ids = uris.map { ContentUris.parseId(it).toString() }
        val where = "${Media._ID} IN (${ids.joinToString { "?" }})"
        val visible = source.query(Media.EXTERNAL_CONTENT_URI, arrayOf(Media._ID),
            "$where AND ${Media.SIZE} > 0", ids.toTypedArray(), null)?.use { it.count }
        if (visible == ids.size) return app
        for (uri in uris) check(source.openFileDescriptor(uri, "r")?.use { it.statSize > 0 } == true)
        val pending = ContentResolver.wrap(object : ContentProvider() {
            override fun onCreate() = true
            @Suppress("DEPRECATION")
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                               selectionArgs: Array<out String>?, sortOrder: String?): android.database.Cursor? {
                val args = requireNotNull(selectionArgs)
                check(uri == Media.EXTERNAL_CONTENT_URI && args.all(ids::contains))
                return source.query(MediaStore.setIncludePending(uri), projection,
                    "${Media._ID} IN (${args.joinToString { "?" }}) AND ${Media.IS_PENDING} = 1",
                    args, sortOrder)
            }
            override fun openFile(uri: Uri, mode: String) =
                source.openFileDescriptor(uri.also { check(it in uris && mode == "r") }, mode)
            override fun getType(uri: Uri) = "image/png"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Read only")
            override fun update(uri: Uri, values: ContentValues?, sel: String?, args: Array<out String>?): Int = error("Read only")
            override fun delete(uri: Uri, sel: String?, args: Array<out String>?): Int = error("Read only")
        })
        return object : Application() {
            override fun getContentResolver() = pending
            override fun getApplicationContext() = app.applicationContext
        }
    }

    @Test fun switchAndReturnReuseFeatures() {
        val context = rule.activity
        assumeTrue(File(context.noBackupFilesDir, "wd-vit-v3/model.onnx").isFile)
        assumeTrue(File(context.noBackupFilesDir, "dinov2-small/model.onnx").isFile)
        val created = mutableListOf<Uri>()
        val resolver = context.contentResolver
        try {
            val photos = List(4) { index ->
                val name = "wd-ui-${UUID.randomUUID()}.png"
                val uri = checkNotNull(resolver.insert(Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                    put(Media.DISPLAY_NAME, name)
                    put(Media.MIME_TYPE, "image/png")
                    put(Media.RELATIVE_PATH, "Pictures")
                    put(Media.IS_PENDING, 1)
                }))
                created.add(uri)
                val bitmap = Bitmap.createBitmap(448, 320, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bitmap)
                    canvas.translate(index * 2f, 0f)
                    val paint = Paint().apply { color = Color.BLUE }
                    if (index % 2 == 0) canvas.drawCircle(220f, 160f, 112f, paint)
                    else canvas.drawRect(108f, 48f, 332f, 272f, paint)
                    checkNotNull(resolver.openOutputStream(uri)).use {
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                } finally {
                    bitmap.recycle()
                }
                MediaItem(ContentUris.parseId(uri), name, "", 0, 0, "image/png", MediaType.IMAGE)
            }
            val hearts = photos.take(2).map { it.contentUri.toString() }.toSet()
            val app = fixtureApp(context.application, created)
            lateinit var trial: WdTrialState
            rule.runOnUiThread { context.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            rule.setContent {
                LocalGalleryTheme {
                    val nav = rememberNavController()
                    val gallery = viewModel<GalleryViewModel>()
                    NavHost(nav, startDestination = "test") {
                        composable("test") {
                            trial = viewModel { WdTrialState(app) }
                            HeartTrialScreen(photos, hearts, null, {}, {}, { items, index ->
                                gallery.openPager(items, index, items[index].id)
                                nav.navigate("pager")
                            }, {})
                        }
                        composable("pager") { FullScreenPagerScreen(gallery, nav) }
                    }
                }
            }
            rule.onNodeWithText(ComparisonEntry).performClick()
            rule.runOnIdle { assertTrue(trial.progress == null && trial.report == null) }
            rule.onNodeWithText("开始对比").performClick()
            fun awaitBatch() {
                rule.waitUntil(timeoutMillis = 120_000) {
                    trial.problem != null || (trial.progress == null && trial.results != null)
                }
                rule.runOnIdle { check(trial.problem == null) { trial.problem.orEmpty() } }
            }
            awaitBatch()
            val quick = rule.runOnIdle { checkNotNull(trial.results) }
            val report = rule.runOnIdle { checkNotNull(trial.report) }
            assertEquals(4, report.dino.success)
            assertEquals(4, report.mobile.success)
            assertTrue(quick.wd.isEmpty() && !quick.includeWd)
            rule.runOnIdle {
                assertEquals(TrialModel.DINO, trial.model)
                assertEquals(DinoMode.COMBINED, trial.dinoMode)
            }
            rule.onAllNodesWithContentDescription("选择参考红心")[1].performClick()
            rule.onNodeWithText("内容").performClick()
            rule.runOnIdle { assertEquals(DinoMode.CONTENT, trial.dinoMode) }
            rule.onNodeWithText("画风").performClick()
            rule.runOnIdle {
                assertEquals(DinoMode.STYLE, trial.dinoMode)
                assertSame(quick, trial.results)
            }
            rule.onNodeWithText("加入 WD").performClick()
            awaitBatch()
            val original = rule.runOnIdle { checkNotNull(trial.results) }
            val wdReport = rule.runOnIdle { checkNotNull(trial.wdReport) }
            assertTrue(original.includeWd)
            assertEquals(4, wdReport.wd.success)
            assertEquals(0, wdReport.dino.success)
            assertEquals(0, wdReport.mobile.success)
            rule.runOnIdle { assertEquals(TrialModel.WD, trial.model) }
            for (id in original.items.keys) {
                assertSame(quick.dino[id], original.dino[id])
                assertSame(quick.mobile[id], original.mobile[id])
            }
            rule.onNodeWithText("原模型").performClick()
            fun verifyReuse() {
                awaitBatch()
                rule.runOnIdle {
                    assertTrue(trial.model == TrialModel.MOBILE && trial.selection == original.sample.seeds[1])
                    assertSame(report, trial.report)
                    assertSame(wdReport, trial.wdReport)
                    val current = checkNotNull(trial.results)
                    for (id in original.items.keys) {
                        assertSame(original.dino[id], current.dino[id])
                        assertSame(original.wd[id], current.wd[id])
                        assertSame(original.mobile[id], current.mobile[id])
                    }
                }
            }
            verifyReuse()
            rule.onAllNodesWithContentDescription("相似推荐照片")[0].performClick()
            rule.onNodeWithContentDescription("返回").performClick()
            verifyReuse()
            rule.onNodeWithContentDescription("返回心动模式").performClick()
            rule.onNodeWithText(ComparisonEntry).performClick()
            verifyReuse()
            rule.onNodeWithText("WD").performClick()
            rule.runOnIdle { assertEquals(TrialModel.WD, trial.model) }
            rule.onNodeWithText("DINOv2").performClick()
            rule.runOnIdle {
                assertEquals(TrialModel.DINO, trial.model)
                assertEquals(DinoMode.STYLE, trial.dinoMode)
                assertSame(report, trial.report)
            }
        } finally {
            val removed = created.count { runCatching { resolver.delete(it, null, null) }.getOrNull() == 1 }
            assertEquals(created.size, removed)
        }
    }
}
