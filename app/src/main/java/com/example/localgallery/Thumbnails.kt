package com.example.localgallery

import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.decode.BitmapFactoryDecoder
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// 🌟 网格专用缩略图：GIF 只解码首帧、视频用 VideoFrameDecoder 取首帧，避免网格里大量动图/视频同时播放
//    (开启动图预览后，GIF 走默认解码器直接播放动图；开启视频预览后，视频缩略图用 ExoPlayer 循环播放)
@Composable
fun GridImageThumb(
    mediaItem: MediaItem,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    animateGif: Boolean = false,
    videoPreviewMode: VideoPreviewMode = VideoPreviewMode.OFF
) {
    if (mediaItem.isVideo && videoPreviewMode != VideoPreviewMode.OFF) {
        when (videoPreviewMode) {
            VideoPreviewMode.PLAYER -> {
                AnimatedVideoThumb(mediaItem = mediaItem, modifier = modifier, fallbackToFrames = false)
                return
            }
            VideoPreviewMode.FRAMES -> {
                FrameRotatingThumb(mediaItem = mediaItem, modifier = modifier)
                return
            }
            VideoPreviewMode.MIXED -> {
                // 混合模式：真播放优先，并发满的格子回退为抽帧轮播
                AnimatedVideoThumb(mediaItem = mediaItem, modifier = modifier, fallbackToFrames = true)
                return
            }
            VideoPreviewMode.OFF -> Unit
        }
    }
    val context = LocalContext.current
    val model = mediaItem.contentUri
    val isVideo = mediaItem.isVideo
    val playGif = mediaItem.isGif && animateGif
    val request = remember(model, isVideo, playGif) {
        ImageRequest.Builder(context)
            .data(model)
            .apply {
                when {
                    isVideo -> decoderFactory(VideoFrameDecoder.Factory())
                    !playGif -> decoderFactory(BitmapFactoryDecoder.Factory())
                    // 动图预览：不指定解码器，走全局 GIF 解码器，让缩略图直接动起来
                }
            }
            .crossfade(true)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

// 🌟 全局视频预览并发上限：真播放是持续硬解，3 路 1080p 解码器已是较重负载，
//    再多就会抢 CPU/GPU 造成网格卡顿
private val videoPreviewSlotCounter = java.util.concurrent.atomic.AtomicInteger(0)
private const val MAX_VIDEO_PREVIEWS = 3

// 🌟 视频预览缩略图：用 ExoPlayer 循环静音播放，模拟动图效果
//    防护策略：格子稳定停留 400ms 后才创建播放器；全局最多 3 路并发；缓冲设小，降低内存占用
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun AnimatedVideoThumb(mediaItem: MediaItem, modifier: Modifier = Modifier, fallbackToFrames: Boolean = false) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var started by remember(mediaItem.contentUri) { mutableStateOf(false) }

    // 快速滑动时格子很快离开屏幕，400ms 内不会建播放器，避免疯狂创建/销毁
    LaunchedEffect(mediaItem.contentUri) {
        delay(400)
        if (videoPreviewSlotCounter.get() < MAX_VIDEO_PREVIEWS) {
            started = true
        }
    }

    if (started) {
        val player = remember(mediaItem.contentUri) {
            videoPreviewSlotCounter.incrementAndGet()
            ExoPlayer.Builder(context)
                .setLoadControl(
                    DefaultLoadControl.Builder()
                        .setBufferDurationsMs(500, 1500, 500, 500)
                        .build()
                )
                .build().apply {
                    setMediaItem(androidx.media3.common.MediaItem.fromUri(mediaItem.contentUri))
                    repeatMode = Player.REPEAT_MODE_ONE
                    volume = 0f
                    prepare()
                    playWhenReady = true
                }
        }

        DisposableEffect(player) {
            onDispose {
                videoPreviewSlotCounter.decrementAndGet()
                player.release()
            }
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    player.pause()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        AndroidView(
            factory = { ctx ->
                // 🌟 用 TextureView 而不是 SurfaceView：SurfaceView 是独立硬件图层，
                //    不跟随 Compose 滚动平移，网格里多路同时播放会互相重叠
                val view = android.view.LayoutInflater.from(ctx)
                    .inflate(R.layout.video_preview_view, null) as PlayerView
                view.apply {
                    this.player = player
                    setBackgroundColor(android.graphics.Color.BLACK)
                    // 🌟 zoom 模式的内容帧比格子大 (例如 16:9 视频在方格里被放大到 554 宽)，
                    //    必须强制裁剪，否则画面会溢出到相邻格子。clipChildren 对 TextureView
                    //    不一定生效，clipToOutline + 矩形 Outline 是更可靠的强制裁剪手段。
                    clipToOutline = true
                    outlineProvider = object : android.view.ViewOutlineProvider() {
                        override fun getOutline(
                            view: android.view.View,
                            outline: android.graphics.Outline
                        ) {
                            outline.setRect(0, 0, view.width, view.height)
                        }
                    }
                }
            },
            update = { it.player = player },
            modifier = modifier.graphicsLayer { clip = true }
        )
    } else {
        // 未轮到播放 / 并发已满：混合模式回退为抽帧轮播，否则显示静态首帧
        if (fallbackToFrames) {
            FrameRotatingThumb(mediaItem = mediaItem, modifier = modifier)
        } else {
            GridImageThumb(mediaItem = mediaItem, contentDescription = null, modifier = modifier, videoPreviewMode = VideoPreviewMode.OFF)
        }
    }
}

// 🌟 全局抽帧轮播并发信号量：限制同时调用 MediaMetadataRetriever 抽帧的路数，
//    防止大量 MediaCodec 实例同时工作打满解码器。超出的格子不阻塞，直接跳过本帧继续轮询。
private val frameThumbSemaphore = java.util.concurrent.Semaphore(MAX_FRAME_PREVIEWS, true)
private const val MAX_FRAME_PREVIEWS = 6
private const val FRAME_INTERVAL_MS = 600L   // 每路抽帧间隔
private const val FRAME_STEP_MS = 500L       // 每帧前进的时间步长 (0.5 秒)
private const val FRAME_THUMB_SIZE = 176     // 抽帧缩放边长 (px)，越小越省，画面越糊

// 🌟 抽帧轮播预览：用 MediaMetadataRetriever 每秒抽 1~2 帧关键帧，做成低帧率幻灯片循环。
//    相比 ExoPlayer 真播放，省掉了解码器持续解码 + SurfaceTexture 逐帧合成，消耗只有零头，
//    因此几乎所有可见格子都能同时"动起来" (通过信号量控制同时抽帧的路数)。
@Composable
fun FrameRotatingThumb(mediaItem: MediaItem, modifier: Modifier = Modifier) {
    val filePath = mediaItem.path
    val contentUri = mediaItem.contentUri
    val fallbackDurationMs = mediaItem.duration
    var frame by remember(contentUri) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(contentUri) {
        // 与真播放一致：格子稳定停留 400ms 后再开始抽帧，避免快速滑动时疯狂创建/销毁
        delay(400)
        val retriever = try {
            MediaMetadataRetriever().apply { setDataSource(filePath) }
        } catch (e: Exception) {
            null
        }
        if (retriever == null) return@LaunchedEffect
        try {
            // 视频时长 (us)。MediaStore 没给就用 retriever 拿，再不行兜底 5 秒
            var durationUs = if (fallbackDurationMs > 0) fallbackDurationMs * 1000L else 0L
            if (durationUs <= 0) {
                durationUs = try {
                    (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
                } catch (e: Exception) { 0L }
            }
            val totalUs = if (durationUs > 0) durationUs else 5_000_000L
            val stepUs = FRAME_STEP_MS * 1000L
            var posUs = 0L
            while (true) {
                // 获取不到信号量就跳过本帧 (让别人先抽)，下一轮再试
                if (frameThumbSemaphore.tryAcquire(200, TimeUnit.MILLISECONDS)) {
                    try {
                        val bmp = withContext(Dispatchers.IO) {
                            retriever.getScaledFrameAtTime(
                                posUs,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                FRAME_THUMB_SIZE,
                                FRAME_THUMB_SIZE
                            )
                        }
                        if (bmp != null) {
                            frame = bmp.asImageBitmap()
                        }
                    } catch (e: Exception) {
                        // 个别帧解码失败直接跳过，不影响整体
                    } finally {
                        frameThumbSemaphore.release()
                    }
                }
                posUs = (posUs + stepUs) % totalUs
                delay(FRAME_INTERVAL_MS)
            }
        } finally {
            try { retriever.release() } catch (e: Exception) {}
        }
    }

    val currentFrame = frame
    if (currentFrame != null) {
        Image(
            bitmap = currentFrame,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        // 首帧还没抽出来之前，先显示静态首帧，避免白屏闪烁
        GridImageThumb(mediaItem = mediaItem, contentDescription = null, modifier = modifier, videoPreviewMode = VideoPreviewMode.OFF)
    }
}

// 🌟 媒体类型角标 (GIF/视频)，叠在缩略图右下角
@Composable
fun MediaTypeBadge(mediaItem: MediaItem, modifier: Modifier = Modifier) {
    val label = when {
        mediaItem.isVideo -> "视频"
        mediaItem.isGif -> "GIF"
        else -> return
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
