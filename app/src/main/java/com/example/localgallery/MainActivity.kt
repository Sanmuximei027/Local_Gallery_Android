package com.example.localgallery

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.activity.compose.BackHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.core.LinearEasing
import coil.ImageLoader
import coil.decode.BitmapFactoryDecoder
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import coil.compose.AsyncImage
import com.example.localgallery.ui.theme.LocalGalleryTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import coil.decode.VideoFrameDecoder
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.concurrent.TimeUnit
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // 🌟 设置全局支持 GIF 的 ImageLoader
        val imageLoader = ImageLoader.Builder(this)
            .components {
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            // 🌟 解决内存溢出闪退：由于开启了 GIF 自动播放，这里必须设置图片缓存和硬件加速控制，防止同时播放太多 GIF 导致 OOM
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
            .allowHardware(false) // 禁用硬件解码，对于部分大体积 GIF 极容易引发底层硬件崩溃，软解更稳定
            .build()
        coil.Coil.setImageLoader(imageLoader)

        enableEdgeToEdge()
        setContent {
            LocalGalleryTheme {
                val navController = rememberNavController()
                // 全局共享的 ViewModel，实现状态持久化和“零延迟”跳转
                val galleryViewModel: GalleryViewModel = viewModel()
                
                val context = LocalContext.current
                LaunchedEffect(Unit) {
                    galleryViewModel.loadSettings(context)
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // 全局自定义壁纸 (现在完美支持静态图和 GIF 动图了)
                    if (galleryViewModel.customWallpaperUri != null) {
                        AsyncImage(
                            model = galleryViewModel.customWallpaperUri,
                            contentDescription = "Background Wallpaper",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // 暗色遮罩，保证上层文字可见 (支持动态护眼)
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
                    }

                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent // 让 Scaffold 变透明，透出背景
                    ) { innerPadding ->
                        GalleryNavHost(
                            navController = navController,
                            viewModel = galleryViewModel,
                            innerPadding = innerPadding // 修复半透明漏底：把 padding 往下传，别在 NavHost 这里统一套
                        )
                    }
                }
            }
        }
    }
}

// 🌟 导航中心
@Composable
fun GalleryNavHost(navController: NavHostController, viewModel: GalleryViewModel, innerPadding: PaddingValues) {
    NavHost(navController = navController, startDestination = "splash") {
        
        // 【0. 闪屏动画页】
        composable("splash") {
            SplashScreen(navController = navController)
        }

        // 【1. 首页：网格展示大封面 (主分类)】
        composable("home") {
            HomeScreen(viewModel = viewModel, navController = navController, modifier = Modifier.padding(innerPadding))
        }
        
        // 【2. 子分类相册页：展示主分类下的各个合集/章节】
        composable("sub_album_list") {
            SubAlbumListScreen(viewModel = viewModel, navController = navController, modifier = Modifier.padding(innerPadding))
        }
        
        // 【3. 相册详情页：网格展示具体子相册内的所有照片】
        composable("album_detail") {
            AlbumDetailScreen(viewModel = viewModel, navController = navController, modifier = Modifier.padding(innerPadding))
        }

        // 【4. 沉浸式全屏图册：支持左右滑动翻页】(🌟 这里不加 innerPadding，实现真正的 100% 满屏无缝黑色背景)
        composable("fullscreen_pager") {
            FullScreenPagerScreen(viewModel = viewModel, navController = navController)
        }

        // 【5. 设置页】
        composable("settings") {
            SettingsScreen(viewModel = viewModel, navController = navController, modifier = Modifier.padding(innerPadding))
        }
    }
}

// =========================================================================
// 页面 0：高级闪屏动画 (Splash Screen)
// =========================================================================
@Composable
fun SplashScreen(navController: NavHostController) {
    // 文字的光泽动画进度
    val shimmerProgress = remember { Animatable(0f) }
    // 整体页面的淡入淡出
    val alphaProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // 第一步：极速淡入静态图标
        alphaProgress.animateTo(1f, androidx.compose.animation.core.tween(400))
        
        // 第二步：文字“光泽般一闪” (扫光特效)
        shimmerProgress.animateTo(
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.tween(
                durationMillis = 1000, 
                easing = LinearEasing
            )
        )
        
        // 稍作停留，然后跳到首页
        delay(400)
        navController.navigate("home") {
            popUpTo("splash") { inclusive = true }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer { alpha = alphaProgress.value }
        ) {
            val primaryColor = MaterialTheme.colorScheme.primary

            // --- 恢复最原始的图标，但是加上发光逻辑 ---
            Icon(
                imageVector = Icons.Default.PhotoLibrary,
                contentDescription = "App Logo",
                modifier = Modifier
                    .size(100.dp)
                    .graphicsLayer(alpha = 0.99f) // 必须加这个触发图层离屏渲染，才能支持 SrcIn 混合模式
                    .drawWithCache {
                        val startX = (shimmerProgress.value * (size.width + 400f)) - 200f
                        
                        val shimmerBrush = Brush.linearGradient(
                            colors = listOf(
                                primaryColor,
                                Color.White.copy(alpha=0.9f),
                                primaryColor
                            ),
                            start = Offset(startX, 0f),
                            end = Offset(startX + 150f, size.height)
                        )
                        
                        onDrawWithContent {
                            drawContent()
                            drawRect(shimmerBrush, blendMode = BlendMode.SrcIn)
                        }
                    },
                tint = primaryColor
            )

            Spacer(modifier = Modifier.height(16.dp))

            // --- 带有扫光特效（光泽般一闪）的文字 ---
            Text(
                text = "PicHub",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = primaryColor,
                modifier = Modifier
                    .graphicsLayer(alpha = 0.99f) // 必须加这个触发图层离屏渲染，才能支持 SrcIn 混合模式
                    .drawWithCache {
                        // 计算光泽当前的 X 坐标位置：从文字的极左边(-200)滑动到极右边(宽度+200)
                        val startX = (shimmerProgress.value * (size.width + 400f)) - 200f
                        
                        // 创建一个横向掠过的光泽画刷
                        val shimmerBrush = Brush.linearGradient(
                            colors = listOf(
                                primaryColor,               // 原始颜色
                                Color.White.copy(alpha=0.9f), // 高亮光泽点 (白光)
                                primaryColor                // 原始颜色
                            ),
                            start = Offset(startX, 0f),
                            end = Offset(startX + 150f, size.height) // 让光带有一点倾斜角度
                        )
                        
                        onDrawWithContent {
                            drawContent()
                            // 用 SrcIn 模式将光泽盖在文字上面 (只保留文字轮廓内的光泽)
                            drawRect(shimmerBrush, blendMode = BlendMode.SrcIn)
                        }
                    }
            )
        }

    }
}

// =========================================================================
// 页面 1：首页 (大封面网格)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: GalleryViewModel, navController: NavHostController, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var permissionGranted by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    // 如果正在搜索，点击返回键会清除搜索框，而不是退出应用
    BackHandler(enabled = viewModel.searchQuery.isNotEmpty()) {
        viewModel.updateSearchQuery("")
    }

    // 动态判断权限 (图片 + 视频都要，Android 13+ 分开申请)
    val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        buildList {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
            if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        }.toTypedArray()
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { result ->
            permissionGranted = result.values.any { it } // 任一种授予即可 (Android 14 部分授权也放行)
            if (permissionGranted) {
                // 有权限了，通知 ViewModel 去扫描（它内部会防重）
                viewModel.loadImagesIfNeeded(context)
            }
        }
    )

    LaunchedEffect(Unit) {
        permissionLauncher.launch(permissionToRequest)
    }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                // 请求永久读取权限，避免重启后失效
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                    viewModel.setCustomWallpaper(context, uri.toString())
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    )

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PicHub",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            // 设置按钮 (动图预览 / 视频横屏)
            IconButton(onClick = { navController.navigate("settings") }) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "设置",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            // 修改壁纸按钮为更高级的图标
            IconButton(onClick = { documentLauncher.launch(arrayOf("image/*")) }) {
                Icon(
                    imageVector = Icons.Default.Wallpaper,
                    contentDescription = "更换壁纸",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        // 添加搜索框 (模糊搜索)
        OutlinedTextField(
            value = viewModel.searchQuery,
            onValueChange = { viewModel.updateSearchQuery(it) }, // 🌟 使用防抖且不卡 UI 的新方法更新搜索
            placeholder = { Text("搜索相册或路径...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "搜索") },
            trailingIcon = {
                if (viewModel.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "清空搜索")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
            shape = RoundedCornerShape(12.dp)
        )

        // 🌟 媒体类型筛选 chips (全部 / 图片 / GIF / 视频)
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val currentFilter = viewModel.mediaFilter
            FilterChip(
                selected = currentFilter == MediaFilter.ALL,
                onClick = { viewModel.updateMediaFilter(MediaFilter.ALL) },
                label = { Text("全部") }
            )
            FilterChip(
                selected = currentFilter == MediaFilter.IMAGES,
                onClick = { viewModel.updateMediaFilter(MediaFilter.IMAGES) },
                label = { Text("图片") }
            )
            FilterChip(
                selected = currentFilter == MediaFilter.GIF,
                onClick = { viewModel.updateMediaFilter(MediaFilter.GIF) },
                label = { Text("GIF") }
            )
            FilterChip(
                selected = currentFilter == MediaFilter.VIDEO,
                onClick = { viewModel.updateMediaFilter(MediaFilter.VIDEO) },
                label = { Text("视频") }
            )
        }

        if (!permissionGranted) {
            Text("请授予读取存储权限，否则无法加载图片。")
        } else if (viewModel.isLoading) {
            Text("正在飞速扫描全盘图库中...")
        } else if (viewModel.categorizedImages.isEmpty()) {
            Text("未扫描到任何图片...")
        } else if (viewModel.mediaFilter != MediaFilter.ALL) {
            // 🌟 筛选平铺网格 (图片 / GIF / 视频)
            FlatMediaGridScreen(viewModel = viewModel, navController = navController)
        } else {
            // 🌟 深度路径搜索过滤 (已转交后台防抖处理，UI 渲染零负担！)
            val filteredMap = viewModel.displayedImages
            val albumNames = filteredMap.keys.toList()

            // 🌟 自定义根目录功能 (不仅将关键词设为顶级相册，而且底层会自动提取它的子文件夹作为章节)
            if (viewModel.searchQuery.isNotEmpty()) {
                ElevatedButton(
                    onClick = {
                        coroutineScope.launch {
                            val query = viewModel.searchQuery.trim()
                            if (query.isNotEmpty()) {
                                val db = AppDatabase.getDatabase(context)
                                // 🌟 核心突破：直接存入 "关键词" 作为一条广义规则！
                                // 分类引擎看到这条规则，会自动拦截包含此路径的图片，将其归为该关键词的专属主相册，同时利用其原有路径名拆分出子章节！
                                db.ruleDao().insertRule(RuleEntity(query, query))
                                
                                viewModel.updateSearchQuery("") // 清空搜索
                                isRefreshing = true
                                viewModel.forceRefreshImages(context) {
                                    isRefreshing = false
                                    android.widget.Toast.makeText(context, "已将包含【$query】的路径设为独立专属相册！原有章节已完美保留！", android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.elevatedButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    elevation = ButtonDefaults.elevatedButtonElevation(
                        defaultElevation = 6.dp,
                        pressedElevation = 2.dp
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "纳入该搜索相册",
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = "纳入该搜索相册",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
            
            if (albumNames.isEmpty() && viewModel.searchQuery.isNotEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("未找到相册 🥺", style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        isRefreshing = true
                        viewModel.forceRefreshImages(context) {
                            isRefreshing = false
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2), // 2列网格
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(albumNames) { topAlbumName ->
                        val subAlbums = filteredMap[topAlbumName]!!
                        
                        // 提取第一张作为封面，并且计算总图片数
                        var totalImages = 0
                        var coverImage: MediaItem? = null
                        for ((_, imgs) in subAlbums) {
                            totalImages += imgs.size
                            if (coverImage == null) coverImage = imgs.first()
                        }

                        if (coverImage != null) {
                            AlbumCoverCard(
                                coverImage = coverImage,
                                albumName = topAlbumName,
                                imageCount = totalImages,
                                animateGif = viewModel.gifPreviewEnabled,
                                videoPreviewMode = viewModel.videoPreviewMode,
                                onClick = {
                                    // 记录当前点击的主相册
                                    viewModel.currentTopAlbumName = topAlbumName
                                    
                                    // 🌟 智能化跳转：如果该大类下只有一个子类（比如只有"全部"），直接跳过二级目录，进入详情
                                    if (subAlbums.size == 1) {
                                        viewModel.currentSubAlbumName = subAlbums.keys.first()
                                        navController.navigate("album_detail")
                                    } else {
                                        // 如果有多个子类（多个章节），进入二级目录
                                        navController.navigate("sub_album_list")
                                    }
                                }
                            )
                        }
                    }
                    item { Spacer(modifier = Modifier.height(40.dp)) }
                }
            }
            }
        }
    }
}

// 首页的精美相册卡片组件
@Composable
fun AlbumCoverCard(coverImage: MediaItem, albumName: String, imageCount: Int, onClick: () -> Unit, animateGif: Boolean = false, videoPreviewMode: VideoPreviewMode = VideoPreviewMode.OFF) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f) // 正方形封面
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 背景封面图 (网格用静态解码，GIF/视频只显示首帧；开启动图预览后 GIF 封面会动，开启视频预览后视频封面会循环播放)
            GridImageThumb(
                mediaItem = coverImage,
                contentDescription = albumName,
                modifier = Modifier.fillMaxSize(),
                animateGif = animateGif,
                videoPreviewMode = videoPreviewMode
            )

            // GIF 相册角标
            if (coverImage.isGif) {
                MediaTypeBadge(
                    mediaItem = coverImage,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                )
            }

            // 底部黑色毛玻璃渐变遮罩 (保护文字可读性)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                        )
                    )
                    .padding(12.dp)
            ) {
                Column {
                    Text(
                        text = albumName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1 // 超长防换行
                    )
                    Text(
                        text = "$imageCount 个",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}



// =========================================================================
// 页面 2：二级分类相册页 (展示主分类下的各个合集/章节)
// =========================================================================
@Composable
fun SubAlbumListScreen(viewModel: GalleryViewModel, navController: NavHostController, modifier: Modifier = Modifier) {
    val topAlbumName = viewModel.currentTopAlbumName
    val subAlbums = viewModel.categorizedImages[topAlbumName] ?: emptyMap()

    Column(modifier = modifier.fillMaxSize()) {
        // 顶部导航栏
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = topAlbumName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        // 网格展示子相册
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
        ) {
            items(subAlbums.keys.toList()) { subAlbumName ->
                val imagesInSubAlbum = subAlbums[subAlbumName]!!
                val coverImage = imagesInSubAlbum.first()

                AlbumCoverCard(
                    coverImage = coverImage,
                    albumName = if (subAlbumName == "全部") topAlbumName else subAlbumName,
                    imageCount = imagesInSubAlbum.size,
                    animateGif = viewModel.gifPreviewEnabled,
                    videoPreviewMode = viewModel.videoPreviewMode,
                    onClick = {
                        viewModel.currentSubAlbumName = subAlbumName
                        navController.navigate("album_detail")
                    }
                )
            }
            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }
}

// =========================================================================
// 页面 3：相册详情页 (所有照片的网格墙)
// =========================================================================
@Composable
fun AlbumDetailScreen(viewModel: GalleryViewModel, navController: NavHostController, modifier: Modifier = Modifier) {
    val albumName = if (viewModel.currentSubAlbumName == "全部") {
        viewModel.currentTopAlbumName
    } else {
        "${viewModel.currentTopAlbumName} - ${viewModel.currentSubAlbumName}"
    }
    val originalImages = viewModel.getCurrentImageList()

    val context = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var extractKeyword by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    var isExtracting by remember { mutableStateOf(false) }

    val images = if (isSearchActive && extractKeyword.isNotBlank()) {
        originalImages.filter {
            it.name.contains(extractKeyword, ignoreCase = true) || it.path.contains(extractKeyword, ignoreCase = true)
        }
    } else {
        originalImages
    }

    val performSearch: () -> Unit = {
        if (extractKeyword.isNotBlank()) {
            isSearchActive = true
            focusManager.clearFocus() // 隐藏键盘
        }
    }

    // 🌟 相册幻灯片：闲置超过设定秒数 (默认 20s，设置里可调) 后，全屏随机轮播相册图片，轻触退出
    var lastActivity by remember { mutableStateOf(System.currentTimeMillis()) }
    var slideshowActive by remember { mutableStateOf(false) }
    val slideshowDelayMs = (viewModel.albumSlideshowDelaySec * 1000L).coerceAtLeast(1000L)

    LaunchedEffect(lastActivity, slideshowDelayMs, viewModel.albumSlideshowEnabled) {
        if (!viewModel.albumSlideshowEnabled) {
            slideshowActive = false
            return@LaunchedEffect
        }
        delay(slideshowDelayMs)
        if (viewModel.albumSlideshowEnabled) {
            slideshowActive = true
        }
    }


    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { lastActivity = System.currentTimeMillis() })
                }
        ) {
        // 顶部导航栏 (改为返回箭头)
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { navController.popBackStack() }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = albumName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )

            // 🌟 半透明磨砂胶囊提取框
            BasicTextField(
                value = extractKeyword,
                onValueChange = { extractKeyword = it; isSearchActive = false },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(
                    color = MaterialTheme.colorScheme.onSurface, 
                    fontSize = 14.sp
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { performSearch() }),
                decorationBox = { innerTextField ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .widthIn(min = 110.dp, max = 150.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search, 
                            contentDescription = "提取", 
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { performSearch() }, 
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (extractKeyword.isEmpty()) {
                                Text("提取提取...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                            }
                            innerTextField()
                        }
                    }
                }
            )
        }

        // 🌟 搜索结果与提取提示横幅
        if (isSearchActive && extractKeyword.isNotBlank()) {
            if (images.isNotEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "找到 ${images.size} 张图片。是否提取为【$extractKeyword】？",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Button(
                            onClick = {
                                if (!isExtracting) {
                                    isExtracting = true
                                    viewModel.extractSpecificImages(
                                        context = context,
                                        imagesToMove = images,
                                        newAlbumName = extractKeyword
                                    ) { count ->
                                        isExtracting = false
                                        isSearchActive = false
                                        val kw = extractKeyword
                                        extractKeyword = ""
                                        Toast.makeText(context, "成功提取 $count 张到【$kw】", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            enabled = !isExtracting,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            if (isExtracting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("提取并刷新中...")
                            } else {
                                Text("确认提取")
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "未找到包含“${extractKeyword}”的图片",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }


        // 🌟 网格展示相册内所有小图 (一行三列)
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)
        ) {
            itemsIndexed(images) { index, image ->
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                    GridImageThumb(
                        mediaItem = image,
                        contentDescription = image.name,
                        animateGif = viewModel.gifPreviewEnabled,
                        videoPreviewMode = viewModel.videoPreviewMode,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable {
                                lastActivity = System.currentTimeMillis()
                                // 记录整个大类平铺列表 + 点击位置，然后去全屏页面！
                                viewModel.openPager(viewModel.getFlattenedImageList(), index, image.id)
                                navController.navigate("fullscreen_pager")
                            }
                    )
                    MediaTypeBadge(
                        mediaItem = image,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    )
                }
            }
        }

        }

        // 🌟 相册幻灯片全屏覆盖：闲置后自动轮播，轻触退出并重置计时
        if (slideshowActive && images.isNotEmpty()) {
            FullscreenSlideshow(
                images = images,
                intervalMs = (viewModel.albumSlideshowIntervalSec * 1000L).coerceAtLeast(1000L),
                blurRadiusDp = viewModel.albumSlideshowBlurPx.dp,
                onDismiss = {
                    slideshowActive = false
                    lastActivity = System.currentTimeMillis()
                }
            )
        }
    }
}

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
    val density = LocalDensity.current
    val mediaItem = images[currentIndex]

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
    ) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }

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

            // 解码成功后用真实尺寸（EXIF 校正）判断方向：onState 回调确保拿到最终位图
            var imageSize by remember(item.contentUri) { mutableStateOf<Size?>(null) }
            val painter = rememberAsyncImagePainter(
                model = request,
                onState = { state ->
                    if (state is AsyncImagePainter.State.Success) {
                        val d = state.result.drawable
                        if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                            imageSize = Size(d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
                        }
                    }
                }
            )

            val aspectReady = imageSize != null
            val isPortrait = aspectReady && imageSize!!.width < imageSize!!.height

            val graphicsModifier = if (isPortrait) {
                // 竖长图旋转 90° 横着播，用 Fit 完整显示全貌，不裁切
                val w = imageSize!!.width
                val h = imageSize!!.height
                val fitScale = min(screenW / w, screenH / h)
                val rotatedFitScale = min(screenW / h, screenH / w)
                val zoom = (rotatedFitScale / fitScale).coerceAtLeast(1f)
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = 90f
                        scaleX = zoom * scale.value
                        scaleY = zoom * scale.value
                    }
            } else {
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    }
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
            // 前景层：完整显示全貌（竖长图旋转横着播）
            Image(
                painter = painter,
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = graphicsModifier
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
    val bgColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (showUI) Color.Transparent else Color.Black,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 300),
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
                    onToggleFullscreen = toggleVideoOrientation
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
    var frame by remember(contentUri) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }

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

// =========================================================================
// 首页筛选平铺网格 (图片 / GIF / 视频)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlatMediaGridScreen(viewModel: GalleryViewModel, navController: NavHostController) {
    val context = LocalContext.current
    var isRefreshing by remember { mutableStateOf(false) }
    val items = viewModel.flatMediaItems

    Box(modifier = Modifier.fillMaxSize()) {
        if (items.isEmpty() && viewModel.mediaFilter != MediaFilter.GIF) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (viewModel.searchQuery.isNotEmpty()) "未找到匹配的媒体 🥺" else "这里还没有内容",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    viewModel.forceRefreshImages(context) {
                        isRefreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                if (viewModel.mediaFilter == MediaFilter.GIF) {
                    // 🌟 GIF chip：不再平铺，直接按分类分组展示 (来源 / 作品)
                    val gifGroups = viewModel.categorizedImages["GIF 动图"] ?: emptyMap()
                    val lowerQuery = viewModel.searchQuery.lowercase()
                    val filteredGroups = remember(gifGroups, lowerQuery) {
                        if (lowerQuery.isEmpty()) {
                            gifGroups
                        } else {
                            gifGroups.mapNotNull { (groupName, imgs) ->
                                val groupMatch = groupName.lowercase().contains(lowerQuery)
                                val filtered = if (groupMatch) imgs else imgs.filter {
                                    it.name.lowercase().contains(lowerQuery) ||
                                    it.path.lowercase().contains(lowerQuery)
                                }
                                if (filtered.isNotEmpty()) groupName to filtered else null
                            }.toMap()
                        }
                    }

                    if (filteredGroups.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (viewModel.searchQuery.isNotEmpty()) "未找到匹配的 GIF 🥺" else "这里还没有内容",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
                        ) {
                            items(filteredGroups.keys.toList()) { groupName ->
                                val imgs = filteredGroups[groupName]!!
                                AlbumCoverCard(
                                    coverImage = imgs.first(),
                                    albumName = groupName,
                                    imageCount = imgs.size,
                                    animateGif = viewModel.gifPreviewEnabled,
                                    videoPreviewMode = viewModel.videoPreviewMode,
                                    onClick = {
                                        viewModel.currentTopAlbumName = "GIF 动图"
                                        viewModel.currentSubAlbumName = groupName
                                        navController.navigate("album_detail")
                                    }
                                )
                            }
                            item { Spacer(modifier = Modifier.height(40.dp)) }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)
                    ) {
                        itemsIndexed(items) { index, item ->
                            Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                                GridImageThumb(
                                    mediaItem = item,
                                    contentDescription = item.name,
                                    animateGif = viewModel.gifPreviewEnabled,
                                    videoPreviewMode = viewModel.videoPreviewMode,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable {
                                            viewModel.openPager(items, index, item.id)
                                            navController.navigate("fullscreen_pager")
                                        }
                                )
                                MediaTypeBadge(
                                    mediaItem = item,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                )
                            }
                        }
                        item { Spacer(modifier = Modifier.height(40.dp)) }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 全屏视频播放页 (ExoPlayer + PlayerView)
// =========================================================================
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPlayerPage(image: MediaItem, isCurrentPage: Boolean, onToggleFullscreen: () -> Unit) {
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

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
                controllerAutoShow = true
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        update = { view ->
            // 🌟 横屏播放：始终显示全屏按钮，点击切换横/竖屏
            view.setFullscreenButtonClickListener { onToggleFullscreen() }
        },
        modifier = Modifier.fillMaxSize()
    )
}

// =========================================================================
// 页面 5：设置页 (动图预览 / 视频预览)
// =========================================================================
@Composable
fun SettingsScreen(viewModel: GalleryViewModel, navController: NavHostController, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "设置",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                // 动图预览开关
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("动图预览", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "在相册网格中直接播放 GIF 动图，不点开也动起来",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = viewModel.gifPreviewEnabled,
                        onCheckedChange = { viewModel.updateGifPreviewEnabled(it) }
                    )
                }
                HorizontalDivider()
                // 🌟 视频预览模式选择（可收起，避免占空间）
                var videoSectionExpanded by remember { mutableStateOf(false) }
                val videoArrowRotation by animateFloatAsState(
                    targetValue = if (videoSectionExpanded) 180f else 0f,
                    label = "videoSectionArrow"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { videoSectionExpanded = !videoSectionExpanded }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("视频预览模式", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "在相册网格中直接预览视频，不点开也能看到画面在动",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = if (videoSectionExpanded) "收起视频预览设置" else "展开视频预览设置",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.graphicsLayer { rotationZ = videoArrowRotation }
                    )
                }
                AnimatedVisibility(visible = videoSectionExpanded) {
                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        val options = listOf(
                            VideoPreviewMode.OFF to "关闭",
                            VideoPreviewMode.PLAYER to "真视频播放（最多 3 路，最流畅）",
                            VideoPreviewMode.FRAMES to "抽帧轮播（低消耗，所有格子都能动）",
                            VideoPreviewMode.MIXED to "混合模式（真播放 + 抽帧兜底，推荐）"
                        )
                        options.forEach { (mode, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.updateVideoPreviewMode(mode) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = viewModel.videoPreviewMode == mode,
                                    onClick = { viewModel.updateVideoPreviewMode(mode) }
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                HorizontalDivider()
                // 🌟 相册幻灯片：相册页闲置后全屏随机轮播图片
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("相册幻灯片", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "相册页闲置后自动全屏随机轮播图片，轻触退出",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = viewModel.albumSlideshowEnabled,
                        onCheckedChange = { viewModel.updateAlbumSlideshowEnabled(it) }
                    )
                }
                if (viewModel.albumSlideshowEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("闲置触发时长", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${viewModel.albumSlideshowDelaySec} 秒",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = viewModel.albumSlideshowDelaySec.toFloat(),
                        onValueChange = { viewModel.updateAlbumSlideshowDelay(it.roundToInt()) },
                        valueRange = 5f..60f,
                        steps = 10
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("5 秒", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.weight(1f))
                        Text("60 秒", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("单图停顿时长", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${viewModel.albumSlideshowIntervalSec} 秒",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = viewModel.albumSlideshowIntervalSec.toFloat(),
                        onValueChange = { viewModel.updateAlbumSlideshowInterval(it.roundToInt()) },
                        valueRange = 3f..30f,
                        steps = 8
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("3 秒", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.weight(1f))
                        Text("30 秒", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("背景模糊度", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${viewModel.albumSlideshowBlurPx} px",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = viewModel.albumSlideshowBlurPx.toFloat(),
                        onValueChange = { viewModel.updateAlbumSlideshowBlur(it.roundToInt()) },
                        valueRange = 0f..80f,
                        steps = 7
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.weight(1f))
                        Text("80", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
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


