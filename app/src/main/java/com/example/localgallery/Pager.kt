package com.example.localgallery

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import com.google.gson.JsonParseException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

// 🌟 相册幻灯片全屏覆盖：随机抽相册里的图，停顿时长与背景模糊度可在设置里调，带渐入渐出与缓慢放大，轻触任意处退出
@Composable
fun FullscreenSlideshow(
    images: List<MediaItem>,
    intervalMs: Long,
    blurRadiusDp: Dp,
    onDismiss: () -> Unit
) {
    val slideIntervalMs = intervalMs
    val fadeDurationMs = 800
    var currentIndex by remember { mutableStateOf(images.indices.random()) }

    LaunchedEffect(images.size) {
        while (true) {
            delay(slideIntervalMs)
            if (images.size > 1) {
                var next: Int
                do {
                    next = images.indices.random()
                } while (next == currentIndex)
                currentIndex = next
            }
        }
    }

    // 缓慢放大效果 (Ken Burns)：每换一张图，从 1.0 匀速放大到 1.15，与轮播周期同步
    val scale = remember { Animatable(1f) }
    LaunchedEffect(currentIndex) {
        scale.snapTo(1f)
        scale.animateTo(1.15f, animationSpec = tween(durationMillis = slideIntervalMs.toInt(), easing = LinearEasing))
    }

    val context = LocalContext.current
    val mediaItem = images[currentIndex]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
    ) {
        Crossfade(
            targetState = mediaItem,
            animationSpec = tween(fadeDurationMs),
            label = "slideshow_crossfade"
        ) { item ->
            val request = remember(item.contentUri, item.isVideo) {
                ImageRequest.Builder(context)
                    .data(item.contentUri)
                    .apply {
                        // 视频只取首帧当幻灯片静态图，避免全屏播放视频
                        if (item.isVideo) decoderFactory(VideoFrameDecoder.Factory())
                    }
                    .crossfade(true)
                    .build()
            }

            // 背景层：同一张图模糊铺满，照片未覆盖的地方透出它，避免死黑
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(radius = blurRadiusDp)
                    .alpha(0.8f)
            )
            // 前景层：完整显示全貌
            Image(
                painter = rememberAsyncImagePainter(model = request),
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    }
            )
        }
        Text(
            text = "轻触退出轮播",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)
        )
    }
}

// =========================================================================
// 页面 3：沉浸式全屏图册 (支持左右滑动翻页)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenPagerScreen(viewModel: GalleryViewModel, navController: NavHostController) {
    // 🌟 全屏翻页数据源 (相册平铺 or 筛选平铺)，由点击来源决定
    val images = viewModel.pagerList

    // 定位到刚刚点击的那张图在全局列表中的位置
    val initialIndex = images.indexOfFirst { it.id == viewModel.currentImageId }.takeIf { it >= 0 } ?: 0

    val pagerState = rememberPagerState(
        initialPage = initialIndex,
        pageCount = { images.size }
    )
    val currentImage = images.getOrNull(pagerState.currentPage) ?: return
    val currentUri = currentImage.contentUri
    val analysisByPhoto = remember { mutableStateMapOf<Uri, PhotoAnalysis>() }
    val currentAnalysis = analysisByPhoto[currentUri]
    var analysisExpanded by remember(currentUri) { mutableStateOf(false) }
    var observingAnalysis by remember(currentUri) { mutableStateOf(false) }
    var arcballBoxId by remember(currentUri) { mutableStateOf<Long?>(null) }
    var analysisTool by remember(currentUri) { mutableStateOf(PhotoAnalysisTool.Brush) }
    var currentViewport by remember(currentUri) { mutableStateOf<PhotoViewport?>(null) }
    val editingAnalysis = analysisExpanded && !observingAnalysis
    val selectedBoxId = currentAnalysis?.selectedBoxId
    val arcballOpen = editingAnalysis && analysisTool == PhotoAnalysisTool.Box &&
        currentAnalysis?.boxesVisible == true && !currentAnalysis.creatingBox &&
        arcballBoxId != null && arcballBoxId == selectedBoxId
    LaunchedEffect(selectedBoxId) {
        if (arcballBoxId != selectedBoxId) arcballBoxId = null
    }

    fun closeAnalysis() {
        currentAnalysis?.cancelBox()
        currentAnalysis?.cancelBoxCreation()
        analysisExpanded = false
        arcballBoxId = null
    }

    fun observeAnalysis() {
        currentAnalysis?.cancelBoxCreation()
        currentAnalysis?.cancelBox()
        observingAnalysis = true
    }
    
    // 控制底部详情面板的显示状态
    val sheetState = rememberModalBottomSheetState()
    var showBottomSheet by remember { mutableStateOf(false) }
    
    // 控制屏幕上的小部件 (返回箭头、信息按钮等) 是否显示 (沉浸式体验)
    var showUI by remember { mutableStateOf(true) }
    var showCommandMenu by remember { mutableStateOf(false) }
    var showTagPanel by remember { mutableStateOf(false) }
    var showTagManager by remember { mutableStateOf(false) }
    var quickTagVersion by remember { mutableIntStateOf(0) }
    var undoRemovedTag by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(undoRemovedTag) {
        if (undoRemovedTag != null) {
            delay(4000)
            undoRemovedTag = null
        }
    }

    // Keep preview settings while paging, without modifying the file or analysis layers.
    var levels by remember { mutableStateOf(PhotoLevels()) }
    var showLevels by remember(currentUri) { mutableStateOf(false) }
    val toneFilters = remember(levels) { levels.filters() }
    val grayscaleEnabled = levels.mode == ToneMode.Gray
    fun toggleGray() {
        levels = levels.copy(mode = if (grayscaleEnabled) ToneMode.Original else ToneMode.Gray)
    }

    // 🌟 视频横屏播放：点击全屏按钮在横/竖屏之间切换；退出全屏页时恢复竖屏
    val context = LocalContext.current
    val analysisStore = remember(viewModel, context) { viewModel.photoAnalysisStore(context) }
    var brush by remember(analysisStore) { mutableStateOf(analysisStore.brush()) }
    val writeErrors by analysisStore.writeErrors.collectAsState()
    var loadFailed by remember(currentUri) { mutableStateOf(false) }
    LaunchedEffect(currentUri) {
        if (currentImage.isVideo || currentUri in analysisByPhoto) return@LaunchedEffect
        val key = currentUri.toString()
        val document = try {
            analysisStore.load(key)
        } catch (_: IOException) {
            loadFailed = true
            return@LaunchedEffect
        } catch (_: JsonParseException) {
            loadFailed = true
            return@LaunchedEffect
        }
        analysisByPhoto[currentUri] = withContext(Dispatchers.Default) {
            PhotoAnalysis(document, analysisStore::saveBoxDefaults) { analysisStore.save(key, it) }
        }
    }
    val toggleVideoOrientation: () -> Unit = remember(context) {
        {
            val activity = context.findActivity()
            if (activity != null) {
                val isLandscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                activity.requestedOrientation = if (isLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
            }
        }
    }
    val handleBack: () -> Unit = {
        context.findActivity()?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        navController.popBackStack()
    }
    BackHandler {
        when {
            showTagManager -> showTagManager = false
            showTagPanel -> showTagPanel = false
            showLevels -> showLevels = false
            showCommandMenu -> showCommandMenu = false
            observingAnalysis -> observingAnalysis = false
            arcballOpen -> arcballBoxId = null
            analysisExpanded -> closeAnalysis()
            else -> handleBack()
        }
    }

    // 🌟 视频页强制显示顶部栏 (保证返回按钮可用)
    LaunchedEffect(pagerState.currentPage) {
        showCommandMenu = false
        showTagPanel = false
        showTagManager = false
        quickTagVersion = 0
        undoRemovedTag = null
        if (images.getOrNull(pagerState.currentPage)?.mediaType == MediaType.VIDEO) {
            showUI = true
        }
    }
    
    // 🌟 动态背景色动画：显示 UI 时保持透明以透出动态壁纸，隐藏 UI (沉浸模式) 时渐变为纯黑！
    val bgColor by animateColorAsState(
        targetValue = if (showUI && !observingAnalysis) Color.Transparent else Color.Black,
        animationSpec = tween(durationMillis = 300),
        label = "bg_color"
    )
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !editingAnalysis || analysisTool == PhotoAnalysisTool.Browse,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val image = images[page]

            // 🌟 视频页：直接交给 ExoPlayer 播放
            if (image.mediaType == MediaType.VIDEO) {
                VideoPlayerPage(
                    image = image,
                    isCurrentPage = page == pagerState.currentPage,
                    onToggleFullscreen = toggleVideoOrientation,
                    pagerBlurEnabled = viewModel.pagerBlurEnabled,
                    blurRadiusPx = viewModel.albumSlideshowBlurPx,
                    grayscaleEnabled = grayscaleEnabled
                )
            } else {
                val viewport = remember(image.contentUri) { PhotoViewport() }
                val analysis = analysisByPhoto[image.contentUri]
                val rotation = analysis?.rotation ?: 0
                val isCurrentPage = page == pagerState.currentPage
                if (isCurrentPage) SideEffect { currentViewport = viewport }

                LaunchedEffect(page, rotation) {
                    viewport.reset()
                }
                val photoGestures = if (editingAnalysis && isCurrentPage && analysisTool != PhotoAnalysisTool.Browse &&
                    analysis != null
                ) {
                    Modifier.photoAnalysisInput(
                        analysis = analysis,
                        tool = analysisTool,
                        brush = { brush },
                        boxDefaults = analysisStore::boxDefaults,
                        viewport = viewport
                    )
                } else {
                    Modifier
                        .pointerInput(observingAnalysis) {
                            detectTapGestures(
                                onTap = {
                                    showCommandMenu = false
                                    if (showLevels) showLevels = false
                                    else if (observingAnalysis) observingAnalysis = false
                                    else if (!analysisExpanded) showUI = !showUI
                                },
                                onDoubleTap = if (observingAnalysis) null else { _ -> viewport.toggleZoom() }
                            )
                        }
                        .pointerInput(rotation) {
                            // 🌟 修复手势冲突：只在放大状态下拦截拖拽，保证 1x 比例下 Pager 可以左右滑动！
                            awaitEachGesture {
                                awaitFirstDown()
                                var verticalTravel = 0f
                                var horizontalTravel = 0f
                                var handledTagSwipe = false
                                var zoomedDrag = Offset.Zero
                                var isPanning = false
                                do {
                                    val event = awaitPointerEvent()
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (!analysisExpanded && !observingAnalysis && event.changes.size == 1 &&
                                        viewport.zoom <= 1f && !handledTagSwipe
                                    ) {
                                        verticalTravel += pan.y
                                        horizontalTravel += pan.x
                                        val threshold = 64.dp.toPx()
                                        if (abs(verticalTravel) > threshold &&
                                            abs(verticalTravel) > abs(horizontalTravel) * 1.4f) {
                                            showTagPanel = verticalTravel < 0f
                                            showLevels = false
                                            showCommandMenu = false
                                            if (showTagPanel) showUI = true
                                            handledTagSwipe = true
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                    
                                    // 放大后超过触摸阈值才接管单指拖动，轻触仍可触发单击或双击。
                                    if (viewport.zoom > 1f && event.changes.size == 1 && !isPanning) {
                                        zoomedDrag += pan
                                        isPanning = zoomedDrag.getDistance() > viewConfiguration.touchSlop
                                    }
                                    if (event.changes.size > 1 || (viewport.zoom > 1f && isPanning)) {
                                        viewport.transform(zoom, pan, event.calculateCentroid(useCurrent = false), rotation)
                                        // 消费该事件，不让外层的 HorizontalPager 拿到
                                        event.changes.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                }
                Box(Modifier.fillMaxSize().onSizeChanged { viewport.viewportSize = it }
                    .onGloballyPositioned { viewport.positionInRoot = it.positionInRoot() }.then(photoGestures)) {
                    // 背景层：同图模糊铺满，照片未覆盖处透出它（可设置开关）
                    if (viewModel.pagerBlurEnabled) {
                        AsyncImage(
                            model = image.contentUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            colorFilter = toneFilters.firstOrNull(),
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(radius = viewModel.albumSlideshowBlurPx.dp)
                                .alpha(0.8f)
                                .applyToneLayers(toneFilters)
                        )
                    }
                    // 前景层：完整显示，支持双击/捏合缩放
                    AsyncImage(
                        model = image.contentUri,
                        contentDescription = image.name,
                        contentScale = ContentScale.Fit,
                        onSuccess = { viewport.sourceSize = it.painter.intrinsicSize },
                        onError = { viewport.sourceSize = Size.Unspecified },
                        colorFilter = toneFilters.firstOrNull(),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val scale = viewport.zoom * photoRotationFit(size, viewport.sourceSize, rotation)
                                scaleX = scale
                                scaleY = scale
                                rotationZ = rotation.toFloat()
                                translationX = viewport.pan.x
                                translationY = viewport.pan.y
                            }
                            .applyToneLayers(toneFilters)
                    )
                    if (showUI && analysis != null) {
                        if (analysis.inkVisible && analysis.hasInk) {
                            PhotoAnalysisInkLayer(analysis, viewport, Modifier.matchParentSize())
                        }
                        val boxTool = isCurrentPage && editingAnalysis && analysisTool == PhotoAnalysisTool.Box
                        if ((analysis.boxesVisible && analysis.hasBoxes) || (boxTool && analysis.creatingBox)) {
                            PhotoAnalysisBoxLayer(analysis, viewport,
                                boxTool,
                                Modifier.matchParentSize())
                        }
                    }
                }
            }
        }

        if (showUI && !observingAnalysis) {
            val isFavorite = currentImage.contentUri.toString() in viewModel.favoriteMediaUris
            val isVideo = currentImage.mediaType == MediaType.VIDEO
            val headerAlpha by animateFloatAsState(
                if (currentAnalysis?.boxManipulation != null) 0.14f else 1f, label = "analysis header"
            )
            // 净图状态之外只保留返回、页码和红心。系统栏留出触控空间。
            Row(Modifier.fillMaxWidth().align(Alignment.TopCenter)
                .statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).alpha(headerAlpha),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (analysisExpanded) closeAnalysis() else handleBack() },
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.72f))) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回",
                        tint = Color.White)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("${pagerState.currentPage + 1} / ${images.size}",
                        color = Color.White, fontWeight = FontWeight.Black,
                        modifier = Modifier.clip(CutCornerShape(topEnd = 8.dp,
                            bottomStart = 8.dp))
                            .background(Color.Black.copy(alpha = 0.64f))
                            .padding(horizontal = 12.dp, vertical = 5.dp))
                }
                if (analysisExpanded && !isVideo) {
                    IconButton(onClick = { observeAnalysis() }, modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.72f))) {
                        Icon(Icons.Default.VisibilityOff, "隐藏界面并观察分析", tint = Color.White)
                    }
                } else Spacer(Modifier.size(48.dp))
            }

            if (isVideo) {
                // 视频播放器自带底部控制条，保留原有轻量按钮以避开中央播放键。
                Row(Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                    .padding(end = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconButton(onClick = { toggleGray() },
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.72f))) {
                        Icon(Icons.Default.InvertColors, contentDescription = "灰度模式",
                            tint = if (grayscaleEnabled) Color(0xFFE22327) else Color.White)
                    }
                    IconButton(onClick = { showBottomSheet = true },
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.72f))) {
                        Icon(Icons.Default.Info, contentDescription = "查看属性",
                            tint = Color.White)
                    }
                }
            } else if (showLevels) {
                PhotoLevelsPanel(levels, onChange = { levels = it }, onClose = { showLevels = false },
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp))
            } else if (!showTagPanel) {
                val analysis = currentAnalysis
                val activeViewport = currentViewport
                if (arcballOpen) {
                    PhotoArcball(analysis, onClose = { arcballBoxId = null },
                        modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 61.dp, end = 16.dp))
                }
                PhotoAnalysisToolbar(
                    analysis = analysis,
                    expanded = analysisExpanded,
                    tool = analysisTool,
                    brush = brush,
                    ready = activeViewport?.ready == true,
                    arcballOpen = arcballOpen,
                    storageMessage = when {
                        loadFailed -> "无法读取此照片的分析数据"
                        currentUri.toString() in writeErrors -> "分析数据保存失败"
                        analysis == null -> "正在读取分析数据…"
                        else -> null
                    },
                    onBrushChange = { brush = it },
                    onBrushCommit = { analysisStore.saveBrush(brush) },
                    onToolSelected = {
                        analysis?.cancelBox()
                        analysis?.cancelBoxCreation()
                        arcballBoxId = null
                        analysisTool = it
                    },
                    onToggle = {
                        if (analysisExpanded) closeAnalysis()
                        else {
                            showCommandMenu = false
                            analysisExpanded = true
                        }
                    },
                    onRotate = { analysis?.rotatePhoto() },
                    onCreateBox = {
                        analysisTool = PhotoAnalysisTool.Box
                        arcballBoxId = null
                        analysis?.toggleBoxCreation()
                    },
                    onCenterBox = {
                        if (analysis != null && activeViewport != null) {
                            activeViewport.plane(analysis.rotation)?.let {
                                analysis.addBox(it, activeViewport.viewportSize.toSize().center, analysisStore.boxDefaults())
                            }
                        }
                    },
                    onDuplicateBox = {
                        if (analysis != null) {
                            activeViewport?.plane(analysis.rotation)?.let { analysis.duplicateBox(it.photoSize) }
                        }
                    },
                    onArcballToggle = { arcballBoxId = if (arcballOpen) null else analysis?.selectedBoxId },
                    onObserve = { observeAnalysis() },
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 16.dp)
                )
            }
            if (!isVideo && !showTagPanel && !analysisExpanded && !showLevels) {
                AnimatedVisibility(
                    visible = showCommandMenu,
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                        .padding(start = 8.dp, end = 128.dp, bottom = 16.dp),
                    enter = expandHorizontally(tween(190), expandFrom = Alignment.End) + fadeIn(tween(140)),
                    exit = shrinkHorizontally(tween(150), shrinkTowards = Alignment.End) + fadeOut(tween(110))
                ) {
                    val shape = RoundedCornerShape(50)
                    Row(Modifier.clip(shape).background(Color(0xD91A1920))
                        .border(1.dp, Color.White.copy(alpha = 0.56f), shape)
                        .horizontalScroll(rememberScrollState(), reverseScrolling = true)
                        .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        PagerFloatingAction(Icons.Default.Info, "图片信息", false) {
                            showCommandMenu = false
                            showBottomSheet = true
                        }
                        PagerFloatingAction(Icons.Default.InvertColors, "黑白预览", grayscaleEnabled) {
                            toggleGray()
                        }
                        Box(Modifier.height(48.dp).clickable {
                            showCommandMenu = false
                            showLevels = true
                            levels = levels.copy(mode = ToneMode.Grouped)
                        }.padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            Text("色阶", fontWeight = FontWeight.Black, fontSize = 13.sp,
                                color = if (levels.grouped) Color.White else Color(0xFF1A1920),
                                modifier = Modifier.heightIn(min = 38.dp).clip(shape)
                                    .background(if (levels.grouped) Color(0xFFE22327) else Color(0xFFF8F3EA))
                                    .border(1.dp, Color.White, shape)
                                    .padding(horizontal = 12.dp, vertical = 9.dp))
                        }
                        PagerFloatingAction(
                            icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            label = if (isFavorite) "取消红心" else "加入红心",
                            selected = isFavorite,
                            accent = true
                        ) { viewModel.toggleFavorite(currentImage) }
                    }
                }
                IconButton(onClick = { showCommandMenu = !showCommandMenu },
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .navigationBarsPadding().padding(end = 74.dp, bottom = 16.dp)
                        .size(48.dp)) {
                    val commandShape = CutCornerShape(topStart = 11.dp, bottomEnd = 11.dp)
                    Box(Modifier.size(43.dp).shadow(5.dp, commandShape)
                        .clip(commandShape)
                        .background(if (showCommandMenu || levels.grouped) Color(0xFFE22327)
                            else Color(0xFF1A1920))
                        .border(1.dp, Color.White.copy(alpha = 0.85f), commandShape),
                        contentAlignment = Alignment.Center) {
                        Icon(if (showCommandMenu) Icons.Default.Close else Icons.Default.Tune,
                            contentDescription = if (showCommandMenu) "收起操作" else "打开操作",
                            tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }
            }
        }
        if (showTagPanel && currentImage.mediaType != MediaType.VIDEO) {
            val assigned = viewModel.tagsFor(currentImage).toList()
            val available = viewModel.personalPhotoTags(currentImage)
            val pinned = remember(currentImage.path, quickTagVersion) { mutableStateMapOf<String, Int>() }
            val quickTags = remember(assigned, available, pinned.toMap()) {
                quickPhotoTagOrder(assigned, available, pinned)
            }
            PhotoTagOverlay(
                assigned = assigned,
                quickTags = quickTags,
                photoBottomPx = currentViewport?.let {
                    photoAnalysisBounds(it.viewportSize.toSize(), it.sourceSize, it.zoom, it.pan,
                        currentAnalysis?.rotation ?: 0)?.bottom
                },
                undoTag = undoRemovedTag,
                onDismiss = { showTagPanel = false },
                onToggle = { tag, enabled ->
                    if (viewModel.setPhotoTag(context, currentImage, tag, enabled)) {
                        pinned[tag] = quickTags.indexOf(tag)
                        if (!enabled) undoRemovedTag = tag
                        else if (undoRemovedTag == tag) undoRemovedTag = null
                    }
                },
                onUndo = { tag ->
                    viewModel.setPhotoTag(context, currentImage, tag, true)
                    undoRemovedTag = null
                },
                onManage = { showTagManager = true },
                suggestions = { viewModel.suggestedPhotoTags(currentImage) },
                onAdd = { tag ->
                    if (viewModel.setPhotoTag(context, currentImage, tag, true)) {
                        pinned.clear()
                        pinned[tag] = 0
                        if (undoRemovedTag == tag) undoRemovedTag = null
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
            )
        }
    }

    if (showTagManager && currentImage.mediaType != MediaType.VIDEO) {
        ModalBottomSheet(onDismissRequest = { showTagManager = false },
            containerColor = Color(0xFFF8F3EA),
            shape = CutCornerShape(topStart = 18.dp, topEnd = 18.dp)) {
            PhotoTagManager(
                assigned = viewModel.tagsFor(currentImage).toList(),
                suggestions = viewModel.suggestedPhotoTags(currentImage),
                onRemove = { viewModel.setPhotoTag(context, currentImage, it, false); quickTagVersion++ },
                onAdd = { viewModel.setPhotoTag(context, currentImage, it, true); quickTagVersion++ }
            )
        }
    }

    // 🌟 从底部弹出的属性详情面板 (BottomSheet)
    if (showBottomSheet) {
        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()
        var showMoveDialog by remember { mutableStateOf(false) }

        ModalBottomSheet(
            onDismissRequest = { showBottomSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xFFF8F3EA),
            shape = CutCornerShape(topStart = 18.dp, topEnd = 18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.width(5.dp).height(26.dp)
                        .background(Color(0xFFE22327)))
                    Text("图片详细信息", style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black, color = Color(0xFF1A1920))
                }
                
                val displayAlbumName = if (viewModel.currentSubAlbumName == "全部" ||
                    viewModel.currentSubAlbumName == GalleryViewModel.ALL_SUB_ALBUMS) {
                    viewModel.currentTopAlbumName
                } else {
                    "${viewModel.currentTopAlbumName} - ${viewModel.currentSubAlbumName}"
                }
                DetailItem(title = "当前相册", value = displayAlbumName)
                DetailItem(title = "推测来源", value = currentImage.inferredSource)
                DetailItem(title = "文件名称", value = currentImage.name)
                DetailItem(title = "文件大小", value = currentImage.formattedSize)
                DetailItem(title = "存储路径", value = currentImage.path)
                if (currentImage.mediaType != MediaType.VIDEO) {
                    val currentTags = viewModel.tagsFor(currentImage)
                    DetailItem(title = "照片 Tag", value = currentTags.take(6).joinToString(" · ").ifBlank { "尚未添加" })
                    TextButton(onClick = { showBottomSheet = false; showTagPanel = true; showUI = true }) {
                        Text("编辑照片 Tag  ↑")
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { showMoveDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("移动到自定义相册 (覆盖规则)")
                }
                
                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // --- 移动相册的 Dialog ---
        if (showMoveDialog) {
            var newAlbumName by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showMoveDialog = false },
                title = { Text("移动到新相册") },
                text = {
                    Column {
                        Text("输入你想把这张图片放入的相册名：")
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = newAlbumName,
                            onValueChange = { newAlbumName = it },
                            label = { Text("相册名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (newAlbumName.isNotBlank()) {
                                // 启动协程保存规则到 Room 数据库
                                coroutineScope.launch {
                                    val db = AppDatabase.getDatabase(context)
                                    db.ruleDao().insertRule(RuleEntity(currentImage.path, newAlbumName))
                                    
                                    // 刷新全库
                                    showMoveDialog = false
                                    showBottomSheet = false
                                    viewModel.reloadRulesAndReclassify(context)
                                    context.findActivity()?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                    navController.popBackStack("home", inclusive = false)
                                }
                            }
                        }
                    ) {
                        Text("确定移动")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showMoveDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }
    }
}

@Composable
internal fun PhotoTagOverlay(
    assigned: List<String>,
    quickTags: List<String>,
    photoBottomPx: Float?,
    undoTag: String?,
    onDismiss: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onUndo: (String) -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
    suggestions: () -> List<String> = { quickTags },
    onAdd: (String) -> Unit = { onToggle(it, true) }
) {
    val paper = Color(0xFFF8F3EA)
    var editing by remember { mutableStateOf(false) }
    val ink = Color(0xFF1A1920).copy(alpha = 0.76f)
    val density = LocalDensity.current
    val measure = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelLarge.copy(
        fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Black, letterSpacing = 0.sp
    )
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gutter = 12.dp
        val gap = 6.dp
        val footer = 56.dp
        val rowHeight = with(density) { maxOf(48.dp, 16.sp.toDp() + 24.dp) }
        val clearBottom = photoBottomPx?.let { constraints.maxHeight - it.toInt() } ?: 0
        val rowLimit = with(density) {
            photoTagRowLimit(constraints.maxHeight, clearBottom, footer.roundToPx(), rowHeight.roundToPx())
        }
        val width = constraints.maxWidth - with(density) { 2 * gutter.roundToPx() }
        val rows = remember(quickTags, label, measure, width, density) {
            with(density) {
                val decoration = 2 * 9.dp.roundToPx() + 4.dp.roundToPx() + 14.dp.roundToPx()
                photoTagRows(
                    quickTags.asSequence().map {
                        measure.measure(it.replace('_', ' '), label, maxLines = 1, softWrap = false).size.width + decoration
                    },
                    width, gap.roundToPx(), 64.dp.roundToPx(), 216.dp.roundToPx()
                )
            }
        }
        val starts = remember(rows) { rows.runningFold(0) { start, row -> start + row.size } }
        val selected = remember(assigned) { assigned.toSet() }
        val scroll = rememberLazyListState()
        val dismiss by rememberUpdatedState(onDismiss)
        Box(Modifier.fillMaxWidth().pointerInput(scroll) {
            // A drag that began inside the list must never close the panel on
            // reaching the top. A separate downward gesture at the top can.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (scroll.canScrollBackward || scroll.isScrollInProgress) return@awaitEachGesture
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                    if (!change.pressed || change.id != down.id) break
                    val delta = change.position - down.position
                    if (delta.y < -viewConfiguration.touchSlop ||
                        (abs(delta.x) > viewConfiguration.touchSlop && abs(delta.x) > delta.y)) break
                    if (delta.y > 54.dp.toPx()) {
                        change.consume()
                        dismiss()
                        break
                    }
                }
            }
        }) {
            Canvas(Modifier.matchParentSize()) {
                val stroke = Stroke(width = 1.8.dp.toPx())
                drawArc(paper.copy(alpha = 0.55f), 206f, 120f, false,
                    topLeft = Offset(size.width * 0.22f, size.height * 0.14f),
                    size = Size(size.width * 0.60f, size.height * 0.44f), style = stroke)
                drawArc(paper.copy(alpha = 0.38f), 23f, 112f, false,
                    topLeft = Offset(size.width * 0.08f, size.height * 0.39f),
                    size = Size(size.width * 0.67f, size.height * 0.31f), style = stroke)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = gutter),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (rows.isEmpty() && !editing) {
                    Box(Modifier.height(rowHeight), contentAlignment = Alignment.Center) {
                        Text("还没有 Tag · 点＋创建", color = paper, fontWeight = FontWeight.Bold,
                            modifier = Modifier.background(ink).padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                } else if (rows.isNotEmpty()) {
                    val viewport = with(density) { (rowHeight.roundToPx() * minOf(rows.size, if (editing) 1 else rowLimit)).toDp() }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(viewport).clipToBounds()
                            .testTag("photo-tag-viewport"),
                        state = scroll,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(rows.size) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                rows[row].forEachIndexed { column, size ->
                                    val index = starts[row] + column
                                    val tag = quickTags[index]
                                    val active = tag in selected
                                    PhotoTagSticker(
                                        tag, active, primary = index == 0 && active, label = label,
                                        modifier = Modifier.width(with(density) { size.toDp() }).height(rowHeight),
                                        rotation = if ((row + column) % 2 == 0) -2.5f else 2.5f
                                    ) { onToggle(tag, !active) }
                                }
                            }
                        }
                    }
                }
                if (editing) {
                    val candidates by remember(suggestions) { derivedStateOf(suggestions) }
                    PhotoTagEditor(assigned, candidates, label, onAdd = { tag ->
                        onAdd(tag)
                        scroll.requestScrollToItem(0)
                        editing = false
                    }, onCancel = { editing = false })
                    return@Column
                }
                Row(Modifier.fillMaxWidth().height(footer), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)
                        .clickable { if (undoTag != null) onUndo(undoTag) else onManage() }
                        .clip(CutCornerShape(topEnd = 9.dp, bottomStart = 9.dp)).background(ink)
                        .padding(horizontal = 8.dp, vertical = 5.dp)) {
                        Text("✦  PHOTO / TAG", color = paper, fontSize = 12.sp, lineHeight = 15.sp,
                            fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            undoTag != null -> "已移除 · 点此撤销"
                            scroll.canScrollForward -> "上滑更多 · 点此管理"
                            else -> "管理标签 · ＋添加"
                        },
                            color = paper, fontSize = 11.sp, lineHeight = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.KeyboardArrowDown, "收起标签", tint = paper,
                            modifier = Modifier.size(36.dp).background(ink, RoundedCornerShape(50)))
                    }
                    Row(Modifier.weight(1f).height(48.dp).clickable { editing = true },
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        if (rows.size > rowLimit && assigned.isNotEmpty()) Text("共 ${assigned.size} 个", color = paper, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 5.dp)
                                .background(ink, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 4.dp))
                        Icon(Icons.Default.Add, "输入新标签", tint = paper,
                            modifier = Modifier.size(44.dp).shadow(5.dp, RoundedCornerShape(50))
                                .background(ink, RoundedCornerShape(50))
                                .border(2.dp, paper.copy(alpha = 0.82f), RoundedCornerShape(50)).padding(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoTagSticker(
    tag: String, selected: Boolean, primary: Boolean, label: TextStyle,
    modifier: Modifier, rotation: Float, onClick: () -> Unit
) {
    val fill = (if (primary) Color(0xFFE22327) else Color(0xFF1A1920)).copy(alpha = 0.76f)
    val shape = RoundedCornerShape(50)
    // Rotate only the visual bubble, keeping the full row-height touch target stationary.
    Box(modifier.clickable(onClickLabel = if (selected) "移除标签" else "添加标签", onClick = onClick)) {
        Row(Modifier.fillMaxSize().padding(vertical = if (primary) 4.dp else 6.dp)
            .graphicsLayer(rotationZ = rotation).shadow(4.dp, shape)
            .clip(shape).background(fill).border(2.dp, Color.White.copy(alpha = 0.82f), shape)
            .padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center) {
            Text(tag.replace('_', ' '), color = Color.White, style = label,
                modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(4.dp))
            Icon(if (selected) Icons.Default.Close else Icons.Default.Add, null,
                modifier = Modifier.size(14.dp), tint = Color.White)
        }
    }
}

@Composable
private fun PhotoTagManager(
    assigned: List<String>, suggestions: List<String>,
    onRemove: (String) -> Unit, onAdd: (String) -> Unit
) {
    val ink = Color(0xFF1A1920)
    val red = Color(0xFFE22327)
    var query by remember { mutableStateOf("") }
    val search = remember(assigned, suggestions) { PhotoTagSearch(assigned, suggestions) }
    val name = search.resolve(query)
    val matching = remember(search, query) {
        if (query.isBlank()) suggestions.take(24) else search.matches(query, 60)
    }
    Column(Modifier.fillMaxWidth().heightIn(max = 520.dp)
        .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(6.dp).height(30.dp).background(red))
            Spacer(Modifier.width(9.dp))
            Text("照片 Tag", color = ink, fontSize = 25.sp, fontWeight = FontWeight.Black)
        }
        Text("已添加 · 点击移除", color = ink, fontWeight = FontWeight.Bold)
        if (assigned.isEmpty()) Text("这张图还没有 Tag", color = ink.copy(alpha = 0.65f))
        else Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            assigned.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { tag -> PhotoTagManagerChip("$tag ×", red,
                        modifier = Modifier.weight(1f), onClick = { onRemove(tag) }) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Text("从已有 Tag 添加", color = ink, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = query, onValueChange = { query = it },
            label = { Text("搜索或新建标签") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        if (name != null && name !in matching) {
            Button(onClick = { onAdd(name); query = "" }) { Text("＋ 添加「$name」") }
        } else if (matching.isEmpty()) {
            Text(if (query.isBlank()) "输入名称即可新建标签" else "已添加或名称无效", color = ink.copy(alpha = 0.65f))
        }
        if (matching.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            matching.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { tag -> PhotoTagManagerChip("＋ $tag", ink,
                        modifier = Modifier.weight(1f), onClick = { onAdd(tag) }) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Text("文件名中的可识别词会自动出现；手动修改只保存在 PicHub。",
            color = ink.copy(alpha = 0.65f), fontSize = 11.sp)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PhotoTagManagerChip(label: String, fill: Color, modifier: Modifier = Modifier,
                                onClick: () -> Unit) {
    Box(modifier.height(42.dp).clip(RoundedCornerShape(50)).background(fill)
        .clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center) {
        Text(label.replace('_', ' '), color = Color.White, fontSize = 12.sp,
            fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
private fun PagerFloatingAction(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Box(Modifier.size(38.dp).shadow(5.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(if (accent) Color(0xFFE22327) else Color(0xFFF8F3EA))
            .border(1.dp, Color.White, RoundedCornerShape(50)),
            contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label,
                tint = if (accent) Color.White else if (selected) Color(0xFFE22327)
                    else Color(0xFF1A1920),
                modifier = Modifier.size(19.dp))
        }
    }
}

// 详情面板里的单行数据组件
@Composable
fun DetailItem(title: String, value: String) {
    Column {
        Text(text = title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(text = value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
    }
}

// =========================================================================
// 全屏视频播放页 (ExoPlayer + PlayerView)
// =========================================================================
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPlayerPage(
    image: MediaItem,
    isCurrentPage: Boolean,
    onToggleFullscreen: () -> Unit,
    pagerBlurEnabled: Boolean,
    blurRadiusPx: Int,
    grayscaleEnabled: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val player = remember(image.contentUri) {
        ExoPlayer.Builder(context)
            // 🌟 快进/快退增量改为 5 秒 (默认 15 秒)
            .setSeekBackIncrementMs(5_000)
            .setSeekForwardIncrementMs(5_000)
            .build().apply {
                setMediaItem(androidx.media3.common.MediaItem.fromUri(image.contentUri))
                prepare()
            }
    }

    // 页面销毁时释放播放器；应用退到后台时暂停
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    // 仅当前页自动播放
    LaunchedEffect(isCurrentPage) {
        player.playWhenReady = isCurrentPage
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // 🌟 视频灰度：用 RenderEffect 包住整个播放层 (TextureView)，Android 12+ 生效，老设备自动跳过
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    renderEffect = if (grayscaleEnabled) {
                        RenderEffect.createColorFilterEffect(
                            ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
                        ).asComposeRenderEffect()
                    } else {
                        null
                    }
                }
            }
    ) {
        // 背景层：视频首帧模糊铺满，FIT 播放未覆盖的区域透出它，避免死黑
        if (pagerBlurEnabled) {
            val blurRequest = remember(image.contentUri) {
                ImageRequest.Builder(context)
                    .data(image.contentUri)
                    .decoderFactory(VideoFrameDecoder.Factory())
                    .build()
            }
            AsyncImage(
                model = blurRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(radius = blurRadiusPx.dp)
                    .alpha(0.8f)
            )
        }
        AndroidView(
            factory = { ctx ->
                // 🌟 texture surface + 透明背景：让 FIT 模式下的黑边透出背后的模糊背景
                val view = android.view.LayoutInflater.from(ctx)
                    .inflate(R.layout.video_fullscreen_view, null) as PlayerView
                view.apply {
                    this.player = player
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setFullscreenButtonClickListener { onToggleFullscreen() }
                    // 🌟 控制条不自动弹出，触屏才显示
                    controllerAutoShow = false
                }
                view
            },
            update = { view ->
                // 🌟 横屏播放：始终显示全屏按钮，点击切换横/竖屏
                view.setFullscreenButtonClickListener { onToggleFullscreen() }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

// 从任意 Context 向上回溯找到宿主 Activity (用于切换横竖屏)
fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
