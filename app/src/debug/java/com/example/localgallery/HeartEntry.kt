package com.example.localgallery

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

// Keep only the list of media references while the viewer covers this navigation entry.
// Never put the full ranking, bitmaps or vectors in the saved-state Bundle.
internal class HeartViewerState : ViewModel() {
    var pending: HeartPreview? = null
}

internal data class HeartPreview(
    val sources: Set<String>,
    val model: TrialModel,
    val albums: HeartAlbums,
    val favorites: Set<String>,
    val run: HeartRun?,
    val generations: Map<String, Long>?,
    val feed: HeartFeed
) {
    fun matches(directory: HeartAlbums, hearts: Set<String>, scan: HeartRun?, versions: Map<String, Long>?) =
        albums === directory && favorites == hearts && run === scan && feed.error == null &&
            versions != null && generations == versions
}

// If the device cannot report changes cheaply, revalidate silently using the usual per-file checks.
internal fun mediaGenerations(context: Context): Map<String, Long>? {
    if (Build.VERSION.SDK_INT < 30) return null
    return try {
        MediaStore.getExternalVolumeNames(context).associateWith { MediaStore.getGeneration(context, it) }
            .takeIf { it.isNotEmpty() && it.values.all { generation -> generation > 0 } }
    } catch (_: RuntimeException) {
        null
    }
}

@Composable
internal fun HeartEntry(
    gallery: GalleryViewModel,
    open: (List<MediaItem>, Int) -> Unit,
    back: () -> Unit,
    legacy: @Composable (() -> Unit) -> Unit
) {
    var previous by rememberSaveable { mutableStateOf(false) }
    if (previous) {
        BackHandler { previous = false }
        legacy { previous = false }
        return
    }
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val albums = gallery.categorizedImages
    val favorites = gallery.favoriteMediaUris
    val counts = remember(albums) {
        albums.mapValues { (_, groups) ->
            groups.values.sumOf { group -> group.count { it.mediaType == MediaType.IMAGE } }
        }.filterValues { it > 0 }
    }
    val initial = remember { HeartBackground.restore(context)?.model ?: HeartBackground.lastModel(context) }
    val run by HeartBackground.state.collectAsState()
    val running = run?.feed?.running == true
    var choice by remember { mutableStateOf(initial) }
    val model = run?.model ?: choice
    val viewer = viewModel<HeartViewerState>()
    var snapshot by remember { mutableStateOf(viewer.pending?.takeIf { it.model == model }) }
    var selected by remember { mutableStateOf(snapshot?.sources) }
    val pageScope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var tagMessage by remember(selected, model, running) { mutableStateOf<String?>(null) }
    val preview = snapshot?.takeIf { it.model == model && it.sources == selected }
    var selectionError by remember(model, selected) { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf(false) }
    var notifications by remember { mutableStateOf(HeartNotice.allowed(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = HeartNotice.allowed(context)
        HeartBackground.start(context, model)
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewer.pending = null
                    active = true
                    notifications = HeartNotice.allowed(context)
                }
                Lifecycle.Event.ON_PAUSE -> active = false
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(context) {
        if (selected == null) selected = withContext(Dispatchers.IO) { readHeartSources(context) }
    }

    // Reflect additions and moves discovered by the service in the existing gallery directory.
    var refreshed by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(active, run?.token, running) {
        if (running) refreshed = null
        val token = run?.token ?: return@LaunchedEffect
        if (active && !running && refreshed != token && !token.startsWith("test-")) {
            gallery.forceRefreshImages(context, verifyMembership = true) {
                refreshed = token
                gallery.wdTagRevision++
            }
        }
    }

    // Leaving the page only cancels the read-only preview. The service owns all inference.
    LaunchedEffect(active, selected, model, albums, favorites, run?.token, running) {
        val sources = selected ?: return@LaunchedEffect
        if (!active || running) return@LaunchedEffect
        val versions = withContext(Dispatchers.IO) { mediaGenerations(context) }
        if (preview?.matches(albums, favorites, run, versions) == true) return@LaunchedEffect
        val loaded = try {
            withContext(Dispatchers.IO) {
                val scope = heartScope(albums, favorites, sources)
                var result = HeartFeed(scope.hearts.size, scope.candidates.size)
                if (sources.isNotEmpty() && scope.hearts.isNotEmpty() && scope.candidates.isNotEmpty() &&
                    File(context.noBackupFilesDir, "heart-vectors.db").isFile) {
                    HeartBackground.lock.withLock {
                        HeartVectorCache(context).use { cache ->
                            runHeartScan(context, cache, scope, model, false) { result = it }
                        }
                    }
                }
                result
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            HeartFeed(error = scanError(e))
        } catch (e: OutOfMemoryError) {
            HeartFeed(error = scanError(e))
        }
        snapshot = HeartPreview(sources, model, albums, favorites, run, versions, loaded)
    }
    val current = run?.feed
    val base = current?.takeIf { it.running } ?: preview?.feed
        ?: HeartFeed(checking = true, stage = "核对来源和缓存")
    val directoryChanged = !running && preview != null && preview.albums !== albums
    val photos = remember(base.photos, favorites, albums, selected, directoryChanged) {
        val valid = if (directoryChanged) selected.orEmpty().flatMap { albums[it].orEmpty().values }
            .flatMapTo(hashSetOf()) { it } else null
        base.photos.filter { (valid == null || it in valid) && it.contentUri.toString() !in favorites }
    }
    val feed = base.copy(photos = photos, paused = current?.paused == true,
        failed = current?.failed ?: 0, error = selectionError ?: base.error ?: current?.error)

    HeartFeedScreen(
        feed = feed,
        albums = counts,
        selected = selected.orEmpty(),
        model = model,
        onSelect = { next ->
            selectionError = null
            val settings = heartSources(context)
            try {
                val stream = settings.startWrite()
                try {
                    stream.write(JSONArray(next.toList()).toString().encodeToByteArray())
                    settings.finishWrite(stream)
                } catch (error: IOException) {
                    settings.failWrite(stream)
                    throw error
                }
                if (next != selected) {
                    HeartBackground.select(context, model)
                    choice = model
                    selected = next
                }
            } catch (_: IOException) {
                selectionError = "保存相册选择失败，请检查本机存储空间。"
            }
        },
        onModel = { next ->
            if (next != model) {
                HeartBackground.select(context, next)
                choice = next
            }
        },
        onStart = {
            if (active && !running && !selected.isNullOrEmpty()) {
                if (!asked && Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    asked = true
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else HeartBackground.start(context, model)
            }
        },
        onPause = { HeartBackground.pause(context) },
        onLegacy = { previous = true },
        onToggleFavorite = gallery::toggleFavorite,
        onOpenMedia = { page, index ->
            viewer.pending = if (running) {
                HeartPreview(selected.orEmpty(), model, albums, favorites, run, null,
                    feed.copy(running = false, stage = "", estimateSeconds = null))
            } else preview
            open(page, index)
        },
        onBack = back,
        notifications = notifications,
        importing = importing,
        tagMessage = tagMessage,
        onImportTags = {
            val sources = selected.orEmpty()
            if (active && !running && !importing && sources.isNotEmpty()) {
                importing = true
                tagMessage = "正在核对 WD 缓存…"
                pageScope.launch {
                    try {
                        val count = withContext(Dispatchers.IO) {
                            HeartBackground.lock.withLock {
                                val scope = heartScope(albums, favorites, sources)
                                val keys = heartStamps(context, scope.hearts.values + scope.candidates.values)
                                HeartVectorCache(context).use { cache ->
                                    addWdTags(context, cache, keys) { done ->
                                        tagMessage = "已核对 $done 张 WD 缓存…"
                                    }
                                }
                            }
                        }
                        gallery.wdTagRevision++
                        tagMessage = if (count == 0) "暂无可补充的新标签。"
                            else "已为 $count 张照片补充标签，可在 Tag 页搜索。"
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        tagMessage = scanError(e, "补充 WD 标签")
                    } catch (_: OutOfMemoryError) {
                        tagMessage = "内存不足，稍后可重新补充标签。"
                    } catch (_: LinkageError) {
                        tagMessage = "无法加载本机模型运行库。"
                    } finally {
                        importing = false
                    }
                }
            }
        }
    )
}
