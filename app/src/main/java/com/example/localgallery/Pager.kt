package com.example.localgallery

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    
    // 控制底部详情面板的显示状态
    val sheetState = rememberModalBottomSheetState()
    var showBottomSheet by remember { mutableStateOf(false) }
    
    // 控制屏幕上的小部件 (返回箭头、信息按钮等) 是否显示 (沉浸式体验)
    var showUI by remember { mutableStateOf(true) }

    // 🌟 视频横屏播放：点击全屏按钮在横/竖屏之间切换；退出全屏页时恢复竖屏
    val context = LocalContext.current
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
        handleBack()
    }

    // 🌟 视频页强制显示顶部栏 (保证返回按钮可用)
    LaunchedEffect(pagerState.currentPage) {
        if (images.getOrNull(pagerState.currentPage)?.mediaType == MediaType.VIDEO) {
            showUI = true
        }
    }
    
    // 🌟 动态背景色动画：显示 UI 时保持透明以透出动态壁纸，隐藏 UI (沉浸模式) 时渐变为纯黑！
    val bgColor by animateColorAsState(
        targetValue = if (showUI) Color.Transparent else Color.Black,
        animationSpec = tween(durationMillis = 300),
        label = "bg_color"
    )
    
    // 当前正在全屏查看的图片
    val currentImage = images[pagerState.currentPage]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        HorizontalPager(
            state = pagerState,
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
                    blurRadiusPx = viewModel.albumSlideshowBlurPx
                )
            } else {
                // 加入双击缩放和手势缩放功能
                var scale by remember { mutableFloatStateOf(1f) }
                var offset by remember { mutableStateOf(Offset.Zero) }
                
                // 切换图片时恢复原比例
                LaunchedEffect(page) {
                    scale = 1f
                    offset = Offset.Zero
                }
                
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { showUI = !showUI }, // 单击隐藏或显示 UI
                                onDoubleTap = {
                                    // 双击放大 2 倍，或还原
                                    scale = if (scale > 1f) 1f else 2f
                                    offset = Offset.Zero
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            // 🌟 修复手势冲突：只在放大状态下拦截拖拽，保证 1x 比例下 Pager 可以左右滑动！
                            awaitEachGesture {
                                awaitFirstDown()
                                do {
                                    val event = awaitPointerEvent()
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    
                                    // 正在双指捏合缩放 (超过1个手指)，或者已经是放大状态时，拦截手势！
                                    if (event.changes.size > 1 || scale > 1f) {
                                        scale = (scale * zoom).coerceIn(1f, 5f)
                                        val maxX = (size.width * (scale - 1)) / 2
                                        val maxY = (size.height * (scale - 1)) / 2
                                        
                                        val newOffsetX = offset.x + pan.x * scale
                                        val newOffsetY = offset.y + pan.y * scale
                                        
                                        offset = Offset(
                                            x = newOffsetX.coerceIn(-maxX, maxX),
                                            y = newOffsetY.coerceIn(-maxY, maxY)
                                        )
                                        // 消费该事件，不让外层的 HorizontalPager 拿到
                                        event.changes.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                ) {
                    // 背景层：同图模糊铺满，照片未覆盖处透出它（可设置开关）
                    if (viewModel.pagerBlurEnabled) {
                        AsyncImage(
                            model = image.contentUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(radius = viewModel.albumSlideshowBlurPx.dp)
                                .alpha(0.8f)
                        )
                    }
                    // 前景层：完整显示，支持双击/捏合缩放
                    AsyncImage(
                        model = image.contentUri,
                        contentDescription = image.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
            }
        }

        if (showUI) {
            // 顶部悬浮栏：返回按钮箭头 + 当前页码指示器
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .align(Alignment.TopStart),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = handleBack,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(50))
                ) {
                    Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
                }
                
                Text(
                    text = "${pagerState.currentPage + 1} / ${images.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            // 底部悬浮栏：极其简化的小巧的 [i] 属性按钮
            IconButton(
                onClick = { showBottomSheet = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 32.dp)
                    .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(50))
            ) {
                Icon(imageVector = Icons.Default.Info, contentDescription = "查看属性", tint = Color.White)
            }
        }
    }

    // 🌟 从底部弹出的属性详情面板 (BottomSheet)
    if (showBottomSheet) {
        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()
        var showMoveDialog by remember { mutableStateOf(false) }

        ModalBottomSheet(
            onDismissRequest = { showBottomSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("图片详细信息", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                
                val displayAlbumName = if (viewModel.currentSubAlbumName == "全部") {
                    viewModel.currentTopAlbumName
                } else {
                    "${viewModel.currentTopAlbumName} - ${viewModel.currentSubAlbumName}"
                }
                DetailItem(title = "当前相册", value = displayAlbumName)
                DetailItem(title = "推测来源", value = currentImage.inferredSource)
                DetailItem(title = "文件名称", value = currentImage.name)
                DetailItem(title = "文件大小", value = currentImage.formattedSize)
                DetailItem(title = "存储路径", value = currentImage.path)
                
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
    blurRadiusPx: Int
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val player = remember(image.contentUri) {
        ExoPlayer.Builder(context).build().apply {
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

    Box(modifier = Modifier.fillMaxSize()) {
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
