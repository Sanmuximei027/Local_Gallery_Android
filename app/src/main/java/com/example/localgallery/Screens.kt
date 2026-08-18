package com.example.localgallery

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
