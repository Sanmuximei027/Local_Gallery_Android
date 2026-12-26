package com.example.localgallery

import android.accessibilityservice.AccessibilityService
import android.app.Instrumentation
import android.app.Notification
import android.app.NotificationManager
import android.content.ContentUris
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore.Images.Media
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class HeartBackgroundTest {
    private val test = InstrumentationRegistry.getInstrumentation()
    private val context = test.targetContext
    private val resolver = context.contentResolver
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val database = "background-test-${UUID.randomUUID()}.db"
    private val created = mutableListOf<Uri>()
    private val workers = AtomicInteger()
    private val HeartFeed.done get() = readyHearts + readyCandidates
    private val feed get() = HeartBackground.state.value?.feed
    private val notice get() = manager.activeNotifications.firstOrNull { it.id == HeartNotice.ID }?.notification
    private val deadline = SystemClock.elapsedRealtime() + 135_000L

    private fun waitFor(stage: String, ready: () -> Boolean) {
        while (!ready()) {
            check(SystemClock.elapsedRealtime() < deadline) { "Timeout at $stage, done=${feed?.done}" }
            check(feed?.error == null) { "Scan failed at $stage" }
            Thread.sleep(100)
        }
    }

    private fun record(status: String) {
        test.sendStatus(2, Bundle().apply {
            putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\n$status\n")
        })
    }

    private fun fixture(index: Int): MediaItem {
        val name = "heart-test-${UUID.randomUUID()}.png"
        val uri = checkNotNull(resolver.insert(Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(Media.DISPLAY_NAME, name)
            put(Media.MIME_TYPE, "image/png")
            put(Media.RELATIVE_PATH, "Pictures")
            put(Media.IS_PENDING, 1)
        }))
        created.add(uri)
        val bitmap = DinoSamples.candidates[index].draw()
        try {
            checkNotNull(resolver.openOutputStream(uri)).use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
        return MediaItem(ContentUris.parseId(uri), name, "", 0, 0, "image/png", MediaType.IMAGE)
    }

    @Test fun interruptionShowsStageWithoutPrivateMessage() {
        val error = scanError(IllegalStateException("private-file-name"), "分析全部红心")
        val notification = HeartNotice.build(context, TrialModel.WD, HeartFeed(error = error), "test-error")
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(text.contains("分析全部红心"))
        assertTrue(text.contains("IllegalStateException"))
        assertTrue(!text.contains("private-file-name"))
    }

    @Test fun homePauseAndResume() {
        check(HeartNotice.allowed(context)) { "Scan notifications must be enabled to test the two actions" }
        check(notice == null && HeartBackground.state.value == null && HeartBackground.fixture == null)
        try {
            val images = List(11, ::fixture)
            val scope = HeartScope(images.take(2).associateBy { it.id }, images.drop(2).associateBy { it.id },
                images.mapTo(hashSetOf()) { it.id })
            // Do not read production sources, user favorites or any part of the production cache.
            HeartBackground.fixture = { app, publish ->
                try {
                    check(workers.incrementAndGet() == 1)
                    HeartVectorCache(app, database).use { cache ->
                        runHeartScan(app, cache, scope, TrialModel.WD, true, stamps = { items ->
                            items.associate { item ->
                                check(item.id in scope.visible)
                                item.id to "fixture"
                            }
                        }, publish = publish)
                    }
                } finally {
                    workers.decrementAndGet()
                }
            }
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { HeartBackground.startFixture(it, TrialModel.WD) }
                waitFor("foreground progress") { feed?.let { it.running && it.done >= 1 } == true }
                assertTrue(test.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
                waitFor("activity stopped") { !scenario.state.isAtLeast(Lifecycle.State.STARTED) }
                val before = checkNotNull(feed).done
                waitFor("background progress") {
                    notice?.let {
                        it.flags and Notification.FLAG_FOREGROUND_SERVICE != 0 &&
                            it.extras.getInt(Notification.EXTRA_PROGRESS_MAX) == images.size &&
                            it.extras.getInt(Notification.EXTRA_PROGRESS) > before
                    } == true
                }
                record("WD after HOME: $before -> ${checkNotNull(feed).done} of ${images.size}")
                checkNotNull(notice).actions.single { it.title.toString() == "暂停" }.actionIntent.send()
                waitFor("detached pause") {
                    feed?.let { it.paused && !it.running } == true && workers.get() == 0 &&
                        notice?.actions?.any { it.title.toString() == "继续" } == true
                }
                val paused = checkNotNull(feed).done
                Thread.sleep(4000)
                assertEquals(paused, checkNotNull(feed).done)
                assertEquals(0, workers.get())
                record("Paused at $paused, no worker or progress during 4 s")
                checkNotNull(notice).actions.single { it.title.toString() == "继续" }.actionIntent.send()
                waitFor("resume") { feed?.let { it.running && it.reused >= paused } == true }
                waitFor("completion") {
                    feed?.let { !it.running && !it.paused && it.done == images.size } == true &&
                        workers.get() == 0 && notice == null
                }
                val completed = checkNotNull(feed)
                assertEquals(2, completed.readyHearts)
                assertEquals(9, completed.readyCandidates)
                assertEquals(0, completed.failed)
                assertTrue(completed.reused in paused until images.size)
                record("Resumed WD: ${completed.reused} reused, ${completed.done} complete, notification removed")
            }
        } finally {
            test.runOnMainSync {
                if (feed?.running == true) HeartBackground.pause(context)
            }
            val cleanupDeadline = SystemClock.elapsedRealtime() + 7000L
            while (workers.get() != 0 && SystemClock.elapsedRealtime() < cleanupDeadline) Thread.sleep(100)
            test.runOnMainSync { HeartBackground.clearFixture(context) }
            val removed = created.count { runCatching { resolver.delete(it, null, null) }.getOrNull() == 1 }
            val file = File(context.noBackupFilesDir, database)
            if (file.exists()) assertTrue(SQLiteDatabase.deleteDatabase(file))
            assertEquals(created.size, removed)
        }
    }
}
