package com.example.localgallery

import android.Manifest
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock.elapsedRealtime
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal data class HeartRun(val model: TrialModel, val feed: HeartFeed, val token: String)

internal fun heartSources(context: Context) = AtomicFile(File(context.noBackupFilesDir, "heart-sources.json"))

internal fun readHeartSources(context: Context): Set<String> = try {
    val names = JSONArray(heartSources(context).readFully().decodeToString())
    (0 until names.length()).mapTo(mutableSetOf()) { names.getString(it) }
} catch (_: Exception) {
    emptySet()
}

internal fun scanError(e: Throwable, stage: String = "核对来源和缓存"): String = when (e) {
    is WdProblem -> e.message ?: "请检查本机模型。"
    is SecurityException -> "读取权限已变化，请检查授权后重试。"
    is SQLiteFullException -> "手机存储空间不足，请释放空间后继续。"
    is SQLiteException -> "本机数据库读写失败，请检查存储空间后继续。"
    is ai.onnxruntime.OrtException -> "模型运行失败，请返回心动模式继续。"
    is OutOfMemoryError -> "内存不足，已停止扫描。"
    is LinkageError -> "无法加载本机模型运行库。"
    else -> {
        // Exception messages may contain private URIs or names. Only log the type and our call site.
        val site = e.stackTrace.firstOrNull { it.className.startsWith("com.example.localgallery.") }
        Log.w("HeartScan", "$stage ${e.javaClass.simpleName} ${site?.fileName}:${site?.lineNumber}")
        "「${stage.ifBlank { "扫描" }}」出错（${e.javaClass.simpleName}）。已存进度保留，可继续扫描。"
    }
}

internal object HeartBackground {
    val lock = Mutex()
    private val current = MutableStateFlow<HeartRun?>(null)
    val state = current.asStateFlow()
    // A test request can only run the in-process fixture. It can never fall through to real albums.
    @Volatile var fixture: (suspend (Context, (HeartFeed) -> Unit) -> Unit)? = null

    private fun prefs(context: Context) = context.getSharedPreferences("heart_scan_status", Context.MODE_PRIVATE)

    fun lastModel(context: Context) =
        if (prefs(context).getBoolean("dino", false)) TrialModel.DINO else TrialModel.WD

    fun restore(context: Context): HeartRun? {
        if (current.value == null) {
            val saved = prefs(context)
            val token = saved.getString("paused", null) ?: return null
            current.compareAndSet(null, HeartRun(lastModel(context), HeartFeed(paused = true), token))
        }
        return current.value
    }

    fun update(run: HeartRun) {
        val previous = current.value ?: return
        if (previous.token == run.token) current.compareAndSet(previous, run)
    }

    fun finish(context: Context, run: HeartRun) {
        if (current.value?.token != run.token) return
        if (!run.token.startsWith("test-")) {
            // A paused notification may outlive the process. Never persist or restart a running job.
            prefs(context).edit().putString("paused", run.token.takeIf { run.feed.paused })
                .putBoolean("dino", run.model == TrialModel.DINO).commit()
        }
        update(run.copy(feed = run.feed.copy(photos = emptyList())))
    }

    fun saveSelection(context: Context, model: TrialModel) {
        // Changing scope invalidates the old resume action, never the model choice or vectors.
        prefs(context).edit().remove("paused").putBoolean("dino", model == TrialModel.DINO).apply()
    }

    fun select(context: Context, model: TrialModel) {
        if (current.value?.feed?.running == true) return
        current.value = null
        saveSelection(context, model)
        context.getSystemService(NotificationManager::class.java).cancel(HeartNotice.ID)
    }

    fun startFixture(context: Context, model: TrialModel) = start(context, model, true)

    fun clearFixture(context: Context) {
        fixture = null
        if (current.value?.token?.startsWith("test-") == true) {
            current.value = null
            context.stopService(Intent(context, HeartScanService::class.java))
            context.getSystemService(NotificationManager::class.java).cancel(HeartNotice.ID)
        }
    }

    fun start(context: Context, model: TrialModel, test: Boolean = false) {
        if (current.value?.feed?.running == true) return
        if (!test) select(context, model)
        val token = (if (test) "test-" else "") + UUID.randomUUID()
        val run = HeartRun(model, HeartFeed(running = true, stage = "准备扫描"), token)
        current.value = run
        try {
            context.startForegroundService(HeartScanService.command(context, HeartScanService.START, model, token))
        } catch (_: RuntimeException) {
            current.value = run.copy(feed = HeartFeed(error = "无法启动后台扫描，请返回心动模式重试。"))
        }
    }

    fun pause(context: Context) {
        val run = current.value?.takeIf { it.feed.running } ?: return
        context.startService(HeartScanService.command(context, HeartScanService.PAUSE, run.model, run.token))
    }
}

internal class HeartScanService : Service() {
    companion object {
        const val START = "start"
        const val PAUSE = "pause"
        const val RESUME = "resume"
        fun command(context: Context, action: String, model: TrialModel, token: String) =
            Intent(context, HeartScanService::class.java).setAction(action)
                .putExtra("token", token).putExtra("model", model.name)
    }

    private val owner = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scan: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var refreshLock: Job? = null
    private var activeToken: String? = null
    private val manager get() = getSystemService(NotificationManager::class.java)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val previous = HeartBackground.restore(this)
        val token = intent?.getStringExtra("token")
        if (previous == null || previous.token != token || previous.model.name != intent.getStringExtra("model")) {
            if (scan == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent.action == PAUSE) {
            if (scan == null) stopSelf(startId) else scan?.cancel()
            return START_NOT_STICKY
        }
        if (scan != null) return START_NOT_STICKY
        if (!(intent.action == START && previous.feed.running || intent.action == RESUME && previous.feed.paused)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val run = previous.copy(feed = previous.feed.copy(
            running = true, paused = false, error = null, stage = "更新相册目录", estimateSeconds = null))
        activeToken = token
        HeartBackground.update(run)
        try {
            val notice = HeartNotice.build(this, run.model, run.feed, token)
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(HeartNotice.ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(HeartNotice.ID, notice)
            holdCpu()
        } catch (_: RuntimeException) {
            finish(run, error = "系统暂时无法启动后台扫描，请打开应用后重试。")
            return START_NOT_STICKY
        }
        scan = owner.launch {
            var lastUpdate = 0L
            var last = run.feed
            var paused = false
            var error: String? = null
            try {
                withContext(Dispatchers.IO) {
                    val task = currentCoroutineContext()
                    val publish: (HeartFeed) -> Unit = { value ->
                        last = value
                        task.ensureActive()
                        val live = value.copy(running = true)
                        HeartBackground.update(run.copy(feed = live))
                        val now = elapsedRealtime()
                        if (now - lastUpdate >= 1000 && value.running) {
                            try {
                                manager.notify(HeartNotice.ID, HeartNotice.build(this@HeartScanService, run.model, live, token))
                            } catch (e: RuntimeException) {
                                // A failed refresh must not invalidate a running foreground task.
                                Log.w("HeartScan", "Progress notification: ${e.javaClass.simpleName}")
                            }
                            lastUpdate = now
                        }
                    }
                    HeartBackground.lock.withLock {
                        if (token.startsWith("test-")) {
                            checkNotNull(HeartBackground.fixture)(applicationContext, publish)
                        } else {
                            scanSelected(run.model, publish)
                        }
                    }
                }
                error = last.error
            } catch (_: CancellationException) {
                paused = true
            } catch (e: Exception) {
                error = scanError(e, last.stage)
            } catch (e: OutOfMemoryError) {
                error = scanError(e)
            } catch (e: LinkageError) {
                error = scanError(e)
            } finally {
                if (activeToken == token) finish(run.copy(feed = last), paused, error)
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun scanSelected(model: TrialModel, publish: (HeartFeed) -> Unit) {
        val selected = readHeartSources(this)
        if (selected.isEmpty()) throw WdProblem("请先选择推荐来源相册。")
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
            else Manifest.permission.READ_EXTERNAL_STORAGE
        val fullAccess = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        val albums = loadAlbumIndex(this, strict = true)
        val favorites = getSharedPreferences("gallery_prefs", MODE_PRIVATE)
            .getStringSet("favorite_media_uris", null).orEmpty().toSet()
        val scope = heartScope(albums, favorites, selected)
        currentCoroutineContext().ensureActive()
        if (scope.hearts.isEmpty()) throw WdProblem("没有可读取的红心静态图。")
        if (scope.candidates.isEmpty()) throw WdProblem("所选相册没有可推荐的静态图。")
        publish(HeartFeed(running = true, stage = "核对来源和缓存"))
        HeartVectorCache(this).use { cache ->
            // A partial photo grant cannot tell us whether hidden images were deleted.
            if (fullAccess && checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                cache.prune(scope.visible)
            }
            runHeartScan(this, cache, scope, model, true, publish = publish)
        }
    }

    private fun holdCpu() {
        val cpu = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PicHub:HeartScan")
        cpu.setReferenceCounted(false)
        wake = cpu
        // Renew a bounded lease only while the foreground task is alive.
        cpu.acquire(10 * 60_000L)
        refreshLock = owner.launch {
            while (isActive) {
                delay(5 * 60_000L)
                cpu.acquire(10 * 60_000L)
            }
        }
    }

    private fun releaseCpu() {
        refreshLock?.cancel()
        wake?.let { if (it.isHeld) it.release() }
        wake = null
    }

    private fun finish(run: HeartRun, paused: Boolean = false, error: String? = null) {
        activeToken = null
        releaseCpu()
        val result = run.copy(feed = run.feed.copy(
            running = false, paused = paused, error = error, stage = "", estimateSeconds = null))
        stopForeground(if (paused) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        if (paused || error != null) runCatching {
            manager.notify(HeartNotice.ID, HeartNotice.build(this, result.model, result.feed, result.token))
        }
        scan = null
        HeartBackground.finish(this, result)
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val run = HeartBackground.state.value
        if (run != null && run.token == activeToken) {
            scan?.cancel()
            finish(run, error = "本次后台运行已达系统时限，请回到应用继续。")
        } else stopSelf()
    }

    override fun onDestroy() {
        val interrupted = HeartBackground.state.value?.takeIf { it.token == activeToken }
        activeToken = null
        owner.cancel()
        releaseCpu()
        if (interrupted != null) {
            HeartBackground.finish(this, interrupted.copy(feed = interrupted.feed.copy(
                running = false, paused = true, estimateSeconds = null)))
        }
        super.onDestroy()
    }
}
