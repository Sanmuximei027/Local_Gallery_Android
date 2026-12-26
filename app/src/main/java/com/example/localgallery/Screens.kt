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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as staggeredItemsIndexed
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// =========================================================================
// 页面 0：高级闪屏动画 (Splash Screen)
// =========================================================================
private val AlbumInk = Color(0xFF1A1920)
private val AlbumPaper = Color(0xFFF8F3EA)
private val AlbumRed = Color(0xFFE22327)

private fun NavHostController.popAlbumPage(expectedRoute: String) {
    // 返回动画中的旧页面仍可能收到一次点击；只允许当前页面处理自己的返回。
    if (currentBackStackEntry?.destination?.route == expectedRoute) popBackStack()
}

@Composable
private fun AlbumGraphicHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null
) {
    Box(Modifier.fillMaxWidth().height(88.dp).background(AlbumPaper)) {
        Canvas(Modifier.fillMaxSize()) {
            val redSlash = Path().apply {
                moveTo(size.width * 0.66f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width * 0.92f, size.height * 0.65f)
                lineTo(size.width * 0.55f, size.height * 0.28f)
                close()
            }
            drawPath(redSlash, AlbumRed)
            val plate = Path().apply {
                moveTo(0f, size.height * 0.22f)
                lineTo(size.width * 0.88f, size.height * 0.08f)
                lineTo(size.width * 0.78f, size.height * 0.83f)
                lineTo(0f, size.height)
                close()
            }
            drawPath(plate, AlbumInk)
        }
        Row(Modifier.fillMaxWidth().align(Alignment.CenterStart).padding(end = 22.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回",
                    tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 21.sp,
                    fontWeight = FontWeight.Black, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(subtitle, color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp)
            }
            action?.invoke()
        }
    }
}

@Composable
fun SplashScreen(navController: NavHostController) {
    // 整体淡入进度
    val alphaProgress = remember { Animatable(0f) }
    // 图标与文字的扫光进度（与淡入同时进行，0.62 秒扫完一遍）
    val shimmerProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch { alphaProgress.animateTo(1f, tween(380)) }
        shimmerProgress.animateTo(1f, tween(620, easing = LinearEasing))
        delay(180)
        navController.navigate("pichub") {
            popUpTo("splash") { inclusive = true }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AlbumPaper),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val redRibbon = Path().apply {
                moveTo(0f, size.height * 0.32f)
                lineTo(size.width, size.height * 0.41f)
                lineTo(size.width, size.height * 0.49f)
                lineTo(0f, size.height * 0.59f)
                close()
            }
            drawPath(redRibbon, AlbumRed)
            val inkShard = Path().apply {
                moveTo(size.width * 0.64f, size.height * 0.70f)
                lineTo(size.width, size.height * 0.61f)
                lineTo(size.width, size.height * 0.69f)
                lineTo(size.width * 0.75f, size.height * 0.76f)
                close()
            }
            drawPath(inkShard, AlbumInk)
            repeat(7) { row -> repeat(7) { col ->
                drawCircle(AlbumInk.copy(alpha = 0.75f), radius = 1.dp.toPx(),
                    center = Offset(size.width * 0.74f + col * 6.dp.toPx(),
                        size.height * 0.26f + row * 6.dp.toPx()))
            } }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer {
                alpha = alphaProgress.value
                scaleX = 0.9f + 0.1f * alphaProgress.value
                scaleY = 0.9f + 0.1f * alphaProgress.value
            }
        ) {
            val markShape = CutCornerShape(topStart = 12.dp, bottomEnd = 13.dp)
            Box(Modifier.size(82.dp).graphicsLayer(rotationZ = -7f)
                .clip(markShape).background(AlbumInk), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("P", color = Color.White, fontSize = 43.sp,
                        fontWeight = FontWeight.Black)
                    Text("H", color = AlbumRed, fontSize = 43.sp,
                        fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.height(23.dp))
            Box(Modifier.width(248.dp).height(82.dp).graphicsLayer(rotationZ = -4f)
                .clip(CutCornerShape(topStart = 14.dp, bottomEnd = 18.dp))
                .background(AlbumInk), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Pic", color = Color.White, fontSize = 46.sp,
                        fontWeight = FontWeight.Black)
                    Text("H", color = AlbumRed, fontSize = 46.sp,
                        fontWeight = FontWeight.Black)
                    Text("ub", color = Color.White, fontSize = 46.sp,
                        fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.height(17.dp))
            Text("记录喜欢的画面", color = AlbumInk, fontSize = 16.sp,
                fontWeight = FontWeight.Black)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.width(148.dp).height(3.dp).background(AlbumInk.copy(alpha = 0.15f))) {
                Box(Modifier.width(148.dp * shimmerProgress.value).height(3.dp)
                    .background(AlbumRed))
            }
            Spacer(Modifier.height(9.dp))
            Text("COLLECT  /  VIEW  /  REDISCOVER", color = AlbumInk,
                fontSize = 9.sp, fontWeight = FontWeight.Bold)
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

    // 🌟 封面选择器状态 (首页长按相册触发)
    var showCoverPicker by remember { mutableStateOf(false) }
    var pendingCoverKey by remember { mutableStateOf("") }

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
            // 🌟 文件树 / 网格视图切换按钮
            IconButton(onClick = { viewModel.updateFileTreeMode(!viewModel.fileTreeMode) }) {
                Icon(
                    imageVector = if (viewModel.fileTreeMode) Icons.Default.GridView else Icons.Default.Folder,
                    contentDescription = if (viewModel.fileTreeMode) "切换网格视图" else "切换文件树视图",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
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
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("正在扫描全盘图库...")
                }
            }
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
                    if (viewModel.fileTreeMode && viewModel.searchQuery.isEmpty()) {
                        // 🌟 文件树查看模式：按相册名路径分组
                        FileTreeView(
                            viewModel = viewModel,
                            albumMap = filteredMap,
                            navController = navController,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(viewModel.gridColumns),
                        horizontalArrangement = Arrangement.spacedBy(viewModel.gridSpacingDp.dp),
                        verticalArrangement = Arrangement.spacedBy(viewModel.gridSpacingDp.dp),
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

                        // 优先使用用户自定义封面 (设置里开启"自定义封面"后生效)
                        val customCover = viewModel.resolveAlbumCover(subAlbums, topAlbumName)
                        val finalCover = customCover ?: coverImage

                        if (finalCover != null) {
                            AlbumCoverCard(
                                coverImage = finalCover,
                                albumName = topAlbumName,
                                imageCount = totalImages,
                                animateGif = viewModel.gifPreviewEnabled,
                                videoPreviewMode = viewModel.videoPreviewMode,
                                blurRadiusDp = viewModel.coverBlurRadiusPx.dp,
                                onLongClick = {
                                    showCoverPicker = true
                                    pendingCoverKey = topAlbumName
                                },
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

                // 🌟 首页封面选择器弹窗 (长按相册触发)
                if (showCoverPicker) {
                    val subs = filteredMap[pendingCoverKey] ?: emptyMap()
                    val allImages = subs.values.flatten()
                    CoverPickerDialog(
                        albumKey = pendingCoverKey,
                        images = allImages,
                        currentUri = viewModel.customCovers[pendingCoverKey],
                        onSelect = { item ->
                            viewModel.setAlbumCover(pendingCoverKey, item.contentUri.toString())
                            Toast.makeText(context, "已设置「$pendingCoverKey」的封面", Toast.LENGTH_SHORT).show()
                            showCoverPicker = false
                        },
                        onClear = {
                            viewModel.clearAlbumCover(pendingCoverKey)
                            Toast.makeText(context, "已恢复默认封面", Toast.LENGTH_SHORT).show()
                            showCoverPicker = false
                        },
                        onDismiss = { showCoverPicker = false }
                    )
                }
            }
        }
    }
}

// 首页的精美相册卡片组件
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumCoverCard(
    coverImage: MediaItem,
    albumName: String,
    imageCount: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    animateGif: Boolean = false,
    videoPreviewMode: VideoPreviewMode = VideoPreviewMode.OFF,
    blurRadiusDp: Dp = 0.dp
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f) // 正方形封面
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = CutCornerShape(topEnd = 15.dp, bottomStart = 10.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 背景封面图 (网格用静态解码，GIF/视频只显示首帧；开启动图预览后 GIF 封面会动，开启视频预览后视频封面会循环播放)
            // 磨砂感：开启后给封面盖一层高斯模糊
            GridImageThumb(
                mediaItem = coverImage,
                contentDescription = albumName,
                modifier = if (blurRadiusDp > 0.dp) {
                    Modifier.fillMaxSize().blur(blurRadiusDp)
                } else {
                    Modifier.fillMaxSize()
                },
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

            // 黑色信息板只占封面底部，图片主体仍保留可视面积。
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(AlbumInk.copy(alpha = 0.93f))
                    .padding(horizontal = 11.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(31.dp).background(AlbumRed))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                    Text(
                        text = albumName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1 // 超长防换行
                    )
                    Text(
                        text = "$imageCount 张",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null,
                        tint = Color.White)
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

    // 展示模式切换：true = 封面网格，false = 文字索引列表
    var showGrid by rememberSaveable { mutableStateOf(true) }

    Column(modifier = modifier.fillMaxSize().background(
        AlbumPaper.copy(alpha = viewModel.hubSurfaceOpacity))) {
        AlbumGraphicHeader(
            title = topAlbumName,
            subtitle = "${subAlbums.size} 组 · ${subAlbums.values.sumOf { it.size }} 张",
            onBack = { navController.popAlbumPage("sub_album_list") },
            action = {
                IconButton(onClick = { showGrid = !showGrid },
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(AlbumInk)) {
                Icon(
                    imageVector = if (showGrid) Icons.AutoMirrored.Filled.List else Icons.Default.GridView,
                    contentDescription = if (showGrid) "切换文字索引" else "切换封面网格",
                    tint = Color.White
                )
                }
            }
        )

        if (subAlbums.size > 1) {
            TextButton(
                onClick = {
                    viewModel.currentSubAlbumName = GalleryViewModel.ALL_SUB_ALBUMS
                    navController.navigate("album_detail")
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            ) {
                Box(Modifier.width(5.dp).height(20.dp).background(AlbumRed))
                Spacer(Modifier.width(8.dp))
                Text("查看全部图片 · ${subAlbums.values.sumOf { it.size }} 张",
                    color = AlbumInk, fontWeight = FontWeight.Black)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = AlbumRed)
            }
        }

        if (showGrid) {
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
                        blurRadiusDp = viewModel.coverBlurRadiusPx.dp,
                        onClick = {
                            viewModel.currentSubAlbumName = subAlbumName
                            navController.navigate("album_detail")
                        }
                    )
                }
                item { Spacer(modifier = Modifier.height(40.dp)) }
            }
        } else {
            // 🌟 纯文字索引列表 (无缩略图，点击直接进入)
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(subAlbums.keys.toList()) { subAlbumName ->
                    val imgs = subAlbums[subAlbumName]!!
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.currentSubAlbumName = subAlbumName
                                    navController.navigate("album_detail")
                                }
                                .padding(horizontal = 20.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (subAlbumName == "全部") topAlbumName else subAlbumName,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${imgs.size} 张",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(40.dp)) }
            }
        }
    }
}

// =========================================================================
// 页面 3：相册详情页 (所有照片的网格墙)
// =========================================================================
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumDetailScreen(viewModel: GalleryViewModel, navController: NavHostController, modifier: Modifier = Modifier) {
    val albumName = if (viewModel.currentSubAlbumName == "全部" ||
        viewModel.currentSubAlbumName == GalleryViewModel.ALL_SUB_ALBUMS) {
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

    // 🌟 长按图片设为该相册封面 (待确认)
    var pendingCoverImage by remember { mutableStateOf<MediaItem?>(null) }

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


    Box(modifier = modifier.fillMaxSize().background(
        AlbumPaper.copy(alpha = viewModel.hubSurfaceOpacity))) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { lastActivity = System.currentTimeMillis() })
                }
        ) {
        AlbumGraphicHeader(
            title = albumName,
            subtitle = "${originalImages.size} 张 · 当前相册",
            onBack = { navController.popAlbumPage("album_detail") }
        )
        BasicTextField(
                value = extractKeyword,
                onValueChange = { extractKeyword = it; isSearchActive = false },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(
                    color = AlbumInk,
                    fontSize = 14.sp
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { performSearch() }),
                decorationBox = { innerTextField ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .clip(CutCornerShape(topEnd = 10.dp, bottomStart = 8.dp))
                            .background(AlbumPaper)
                            .border(1.dp, AlbumInk.copy(alpha = 0.28f),
                                CutCornerShape(topEnd = 10.dp, bottomStart = 8.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "搜索相册图片",
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { performSearch() },
                            tint = AlbumRed
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (extractKeyword.isEmpty()) {
                                Text("搜索文件名或路径", fontSize = 12.sp,
                                    color = AlbumInk.copy(alpha = 0.6f))
                            }
                            innerTextField()
                        }
                    }
                }
            )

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


        // 使用原图比例排列，列数与间距继续遵循用户的网格设置。
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(viewModel.gridColumns),
            horizontalArrangement = Arrangement.spacedBy(viewModel.gridSpacingDp.dp),
            verticalItemSpacing = viewModel.gridSpacingDp.dp,
            contentPadding = PaddingValues(start = viewModel.gridSpacingDp.dp,
                end = viewModel.gridSpacingDp.dp, bottom = 18.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            staggeredItemsIndexed(images) { index, image ->
                val ratio = if (image.width > 0 && image.height > 0) {
                    (image.width.toFloat() / image.height).coerceIn(0.65f, 1.45f)
                } else 1f
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(ratio)
                    .clip(CutCornerShape(topEnd = 6.dp, bottomStart = 5.dp))) {
                    GridImageThumb(
                        mediaItem = image,
                        contentDescription = image.name,
                        animateGif = viewModel.gifPreviewEnabled,
                        videoPreviewMode = viewModel.videoPreviewMode,
                        modifier = Modifier
                            .fillMaxSize()
                            .combinedClickable(
                                onClick = {
                                    lastActivity = System.currentTimeMillis()
                                    // 记录整个大类平铺列表 + 点击位置，然后去全屏页面！
                                    val pagerItems = if (isSearchActive && extractKeyword.isNotBlank()) {
                                        images
                                    } else viewModel.getFlattenedImageList()
                                    viewModel.openPager(pagerItems, index, image.id)
                                    navController.navigate("fullscreen_pager")
                                },
                                onLongClick = {
                                    // 长按图片 -> 设为该相册封面 (需确认)
                                    lastActivity = System.currentTimeMillis()
                                    pendingCoverImage = image
                                }
                            )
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

        // 🌟 长按图片设为封面的确认弹窗
        pendingCoverImage?.let { coverImage ->
            val coverKey = if (viewModel.currentSubAlbumName == "全部" ||
                viewModel.currentSubAlbumName == GalleryViewModel.ALL_SUB_ALBUMS) {
                viewModel.currentTopAlbumName
            } else {
                "${viewModel.currentTopAlbumName} / ${viewModel.currentSubAlbumName}"
            }
            AlertDialog(
                onDismissRequest = { pendingCoverImage = null },
                title = { Text("设为封面") },
                text = { Text("将这张图片设为相册「$coverKey」的封面？") },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.setAlbumCover(coverKey, coverImage.contentUri.toString())
                        Toast.makeText(context, "已设为封面", Toast.LENGTH_SHORT).show()
                        pendingCoverImage = null
                    }) { Text("设为封面") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingCoverImage = null }) { Text("取消") }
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

// =========================================================================
// 🌟 文件树查看模式：按相册名树形分组的可展开列表
// =========================================================================
@Composable
fun FileTreeView(
    viewModel: GalleryViewModel,
    albumMap: Map<String, Map<String, List<MediaItem>>>,
    navController: NavHostController,
    modifier: Modifier = Modifier
) {
    // 每个顶级相册的展开/收起状态 (默认展开)
    val expandedState = remember { mutableStateMapOf<String, Boolean>() }

    if (albumMap.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("暂无相册", style = MaterialTheme.typography.bodyLarge)
        }
        return
    }

    LazyColumn(modifier = modifier) {
        // 顶部控制条：相册总数 + 全部展开/收起
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "共 ${albumMap.size} 个相册",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                val allExpanded = albumMap.keys.all { expandedState[it] ?: true }
                TextButton(onClick = {
                    val target = !allExpanded
                    for (k in albumMap.keys) expandedState[k] = target
                }) {
                    Text(if (allExpanded) "全部收起" else "全部展开")
                }
            }
        }

        items(albumMap.keys.toList()) { topAlbumName ->
            val subs = albumMap[topAlbumName] ?: emptyMap()
            val totalCount = subs.values.sumOf { it.size }
            val isExpanded = expandedState[topAlbumName] ?: true

            // 根节点：顶级相册 (纯文字一行，点击展开/收起)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expandedState[topAlbumName] = !isExpanded }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = topAlbumName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$totalCount",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = if (isExpanded) {
                        Icons.Default.KeyboardArrowDown
                    } else {
                        Icons.Default.ChevronRight
                    },
                    contentDescription = if (isExpanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(start = 8.dp, end = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // 子节点：纯文字缩进行，无缩略图，点击直接进入相册
            if (isExpanded) {
                subs.keys.toList().forEach { subAlbumName ->
                    val imgs = subs[subAlbumName] ?: emptyList()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.currentTopAlbumName = topAlbumName
                                viewModel.currentSubAlbumName = subAlbumName
                                navController.navigate("album_detail")
                            }
                            .padding(start = 34.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (subAlbumName == "全部") topAlbumName else subAlbumName,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${imgs.size} 张",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(40.dp)) }
    }
}

// =========================================================================
// 🌟 首页封面选择器弹窗：长按相册卡片触发，选一张图作为该相册封面
// =========================================================================
@Composable
fun CoverPickerDialog(
    albumKey: String,
    images: List<MediaItem>,
    currentUri: String?,
    onSelect: (MediaItem) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedItem by remember {
        mutableStateOf(
            images.firstOrNull { it.contentUri.toString() == currentUri }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择「$albumKey」的封面") },
        text = {
            Column {
                Text(
                    text = "点击图片选择新封面",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (images.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("该相册暂无图片", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                    ) {
                        items(images) { item ->
                            val isSelected = item.contentUri.toString() == selectedItem?.contentUri?.toString()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { selectedItem = item }
                                    .border(
                                        width = if (isSelected) 3.dp else 0.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.Transparent
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    )
                            ) {
                                GridImageThumb(
                                    mediaItem = item,
                                    contentDescription = item.name,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.35f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "已选择",
                                            tint = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    selectedItem?.let { onSelect(it) }
                },
                enabled = selectedItem != null
            ) { Text("设为封面") }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (currentUri != null) {
                    TextButton(onClick = onClear) { Text("恢复默认") }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}
