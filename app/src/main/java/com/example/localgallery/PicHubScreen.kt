package com.example.localgallery

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import coil.compose.AsyncImage
import kotlin.random.Random

private val HubInk = Color(0xFF1A1920)
private val HubPaper = Color(0xFFF8F3EA)
private val HubMuted = Color(0xFFE7DED5)
private val HubAccent = Color(0xFFE22327)
private val HubAccentSoft = Color(0xFFF6DBD7)
private val LocalHubOnSurface = compositionLocalOf { HubInk }

private enum class HubTab { HOME, TAG, ALBUM }
private enum class AlbumMode { FOLDERS, PHOTOS, GIFS, VIDEOS, HEARTS }

/** First working slice of the Figma navigation; image viewing still uses the existing pager. */
@Composable
fun PicHubScreen(
    viewModel: GalleryViewModel,
    navController: NavHostController,
    contentPadding: PaddingValues = PaddingValues()
) {
    val context = LocalContext.current
    val permissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            buildList {
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
                if (Build.VERSION.SDK_INT >= 34) {
                    add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                }
            }.toTypedArray()
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    var hasPermission by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasPermission = result.values.any { it }
        if (hasPermission) viewModel.loadImagesIfNeeded(context)
    }
    val avatarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val persisted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (persisted) viewModel.updateHubAvatar(uri.toString())
        }
    }
    LaunchedEffect(Unit) {
        hasPermission = permissions.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (hasPermission) viewModel.loadImagesIfNeeded(context)
        else permissionLauncher.launch(permissions)
    }

    var tab by rememberSaveable { mutableStateOf(HubTab.HOME) }
    var albumMode by rememberSaveable { mutableStateOf(AlbumMode.FOLDERS) }
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var avatarDialogOpen by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchText by rememberSaveable { mutableStateOf("") }
    var appliedSearch by rememberSaveable { mutableStateOf("") }
    var homeTopRequest by remember { mutableIntStateOf(0) }
    var homeBrowsing by remember { mutableStateOf(false) }
    var albumTopRequest by remember { mutableIntStateOf(0) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var heartTrialOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(drawerOpen || searchOpen || heartTrialOpen ||
        selectedTag != null || tab != HubTab.HOME) {
        when {
            searchOpen -> {
                searchOpen = false
                if (tab == HubTab.TAG) searchText = ""
            }
            drawerOpen -> drawerOpen = false
            heartTrialOpen -> heartTrialOpen = false
            selectedTag != null -> selectedTag = null
            else -> tab = HubTab.HOME
        }
    }
    LaunchedEffect(searchText) {
        if (searchText.isNotBlank()) delay(180)
        appliedSearch = searchText.trim()
    }

    val allMedia = remember(viewModel.categorizedImages) {
        viewModel.categorizedImages.values
            .flatMap { it.values }
            .flatten()
            .distinctBy { it.mediaType to it.id }
            .sortedByDescending { it.dateAdded }
    }
    var tagCatalog by remember { mutableStateOf<PhotoTagCatalog?>(null) }
    var tagsByPath by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var activityByDay by remember { mutableStateOf<Map<LocalDate, Int>>(emptyMap()) }
    LaunchedEffect(allMedia, hasPermission, viewModel.wdTagRevision) {
        if (hasPermission && allMedia.isNotEmpty()) {
            viewModel.wdPhotoTags = loadAddedWdTags(context.applicationContext, allMedia)
        }
    }
    LaunchedEffect(allMedia, viewModel.photoTagOverrides, viewModel.wdPhotoTags) {
        val overrides = viewModel.photoTagOverrides
        val wdTags = viewModel.wdPhotoTags
        val (tags, paths, days) = withContext(Dispatchers.Default) {
            val tagMap = mutableMapOf<String, Int>()
            val pathMap = mutableMapOf<String, Set<String>>()
            val dayMap = mutableMapOf<LocalDate, Int>()
            val zone = ZoneId.systemDefault()
            allMedia.forEach { item ->
                if (item.mediaType != MediaType.VIDEO) {
                    val itemTags = PhotoTagIndex.tagsFor(item.name, overrides[item.path].orEmpty(),
                        wdTags[item.id].orEmpty())
                    pathMap[item.path] = itemTags
                    itemTags.forEach { tag ->
                        tagMap[tag] = (tagMap[tag] ?: 0) + 1
                    }
                    val day = Instant.ofEpochSecond(item.dateAdded).atZone(zone).toLocalDate()
                    dayMap[day] = (dayMap[day] ?: 0) + 1
                }
            }
            Triple(PhotoTagCatalog(tagMap), pathMap, dayMap)
        }
        tagCatalog = tags
        viewModel.popularPhotoTags = tags.popular
        tagsByPath = paths
        activityByDay = days
    }
    val discoveryPhotos = remember(allMedia, viewModel.categorizedImages, viewModel.excludedDiscoveryAlbums) {
        val albumByUri = buildMap {
            viewModel.categorizedImages.forEach { (albumName, subAlbums) ->
                subAlbums.values.forEach { group ->
                    group.forEach { item -> put(item.contentUri.toString(), albumName) }
                }
            }
        }
        DiscoveryMode.entries.associateWith { mode ->
            allMedia.filter { item ->
                item.mediaType == MediaType.IMAGE &&
                    albumByUri[item.contentUri.toString()]?.let { viewModel.isDiscoveryAlbumIncluded(mode, it) } == true
            }
        }
    }
    val daysUsed = remember(context) {
        val firstInstall = context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
        (ChronoUnit.DAYS.between(
            Instant.ofEpochMilli(firstInstall).atZone(ZoneId.systemDefault()).toLocalDate(),
            LocalDate.now()
        ) + 1).coerceAtLeast(1)
    }
    val mediaPool = remember(allMedia, tab, albumMode, viewModel.favoriteMediaUris) {
        when {
            tab != HubTab.ALBUM -> allMedia
            albumMode == AlbumMode.PHOTOS -> allMedia.filter { it.mediaType == MediaType.IMAGE }
            albumMode == AlbumMode.GIFS -> allMedia.filter { it.mediaType == MediaType.GIF }
            albumMode == AlbumMode.VIDEOS -> allMedia.filter { it.mediaType == MediaType.VIDEO }
            albumMode == AlbumMode.HEARTS -> allMedia.filter {
                it.contentUri.toString() in viewModel.favoriteMediaUris
            }
            else -> allMedia
        }
    }
    var visibleMedia by remember(mediaPool) { mutableStateOf(mediaPool) }
    LaunchedEffect(mediaPool, appliedSearch, tab, albumMode, tagsByPath) {
        val query = appliedSearch
        val searchable = tagsByPath
        visibleMedia = if (query.isEmpty() || tab != HubTab.ALBUM || albumMode == AlbumMode.FOLDERS) {
            mediaPool
        } else withContext(Dispatchers.Default) {
            mediaPool.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.path.contains(query, ignoreCase = true) ||
                    searchable[it.path].orEmpty().any { tag -> tag.contains(query, ignoreCase = true) }
            }
        }
    }
    val openMedia: (List<MediaItem>, Int) -> Unit = { items, index ->
        val item = items[index]
        viewModel.openPager(items, index, item.id)
        navController.navigate("fullscreen_pager")
    }

    val wallpaperVisible = viewModel.customWallpaperUri != null
    val onSurface = if (wallpaperVisible && viewModel.hubSurfaceOpacity < 0.65f) Color.White else HubInk
    CompositionLocalProvider(LocalHubOnSurface provides onSurface) {
    Box(modifier = Modifier.fillMaxSize().background(
        if (!wallpaperVisible) HubPaper else HubPaper.copy(alpha = viewModel.hubSurfaceOpacity)
    )) {
        Column(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
            HubHeader(
                tab = tab,
                albumMode = albumMode,
                homeCompact = homeBrowsing || heartTrialOpen,
                onMenu = {
                    if (navController.currentBackStackEntry?.destination?.route == "pichub") {
                        drawerOpen = true
                    }
                },
                onSearch = {
                    if (tab == HubTab.TAG) selectedTag = null
                    if (tab == HubTab.HOME) {
                        tab = HubTab.ALBUM
                        albumMode = AlbumMode.PHOTOS
                    }
                    searchOpen = true
                },
                onHomeTitle = { if (heartTrialOpen) heartTrialOpen = false else homeTopRequest++ },
                onAlbumMode = { albumMode = it; albumTopRequest++ }
            )
            if (tab == HubTab.TAG && searchOpen) {
                val focus = remember { FocusRequester() }
                val keyboard = LocalSoftwareKeyboardController.current
                OutlinedTextField(
                    value = searchText, onValueChange = { searchText = it },
                    placeholder = { Text("搜索全部标签") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).focusRequester(focus),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    trailingIcon = {
                        IconButton(onClick = { searchOpen = false; searchText = "" }) {
                            Icon(Icons.Default.Close, "退出标签搜索")
                        }
                    }
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            Box(modifier = Modifier.weight(1f).then(
                if (tab == HubTab.TAG && searchOpen) Modifier.imePadding() else Modifier
            )) {
                when {
                    !hasPermission -> HubMessage("需要图片读取权限才能显示本地图库") {
                        permissionLauncher.launch(permissions)
                    }
                    viewModel.isLoading -> HubMessage("正在扫描本地图库…")
                    tab == HubTab.HOME && heartTrialOpen -> HeartEntry(
                        viewModel, openMedia, { heartTrialOpen = false }
                    ) { back ->
                        HeartTrialScreen(
                            eligiblePhotos = discoveryPhotos[DiscoveryMode.HEART].orEmpty(),
                            favoriteUris = viewModel.favoriteMediaUris,
                            cachedResult = viewModel.heartTrialResult,
                            onResult = { viewModel.heartTrialResult = it },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onOpenMedia = openMedia,
                            onBack = back
                        )
                    }
                    tab == HubTab.HOME -> HubHome(
                        viewModel = viewModel,
                        dailyPhotos = discoveryPhotos[DiscoveryMode.DAILY].orEmpty(),
                        heartPhotos = discoveryPhotos[DiscoveryMode.HEART].orEmpty(),
                        randomPhotos = discoveryPhotos[DiscoveryMode.RANDOM].orEmpty(),
                        scrollToTopRequest = homeTopRequest,
                        onBrowsingChange = { homeBrowsing = it },
                        edgeFadeStrength = viewModel.hubEdgeFadeStrength,
                        favoriteMediaUris = viewModel.favoriteMediaUris,
                        onToggleFavorite = viewModel::toggleFavorite,
                        animateGif = viewModel.gifPreviewEnabled,
                        videoPreviewMode = viewModel.videoPreviewMode,
                        onOpenMedia = openMedia,
                        onHeartMode = { heartTrialOpen = true }
                    )
                    tab == HubTab.TAG && tagCatalog == null -> HubMessage("正在整理标签…")
                    tab == HubTab.TAG -> HubTagScreen(
                        items = allMedia,
                        catalog = checkNotNull(tagCatalog),
                        recentTags = viewModel.recentPhotoTags,
                        tagsByPath = tagsByPath,
                        query = appliedSearch,
                        selectedTag = selectedTag,
                        onSelectTag = { selectedTag = it; searchText = ""; searchOpen = false },
                        animateGif = viewModel.gifPreviewEnabled,
                        videoPreviewMode = viewModel.videoPreviewMode,
                        edgeFadeStrength = viewModel.hubEdgeFadeStrength,
                        favoriteMediaUris = viewModel.favoriteMediaUris,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenMedia = openMedia
                    )
                    albumMode == AlbumMode.FOLDERS -> HubFolders(
                        albums = viewModel.categorizedImages,
                        query = appliedSearch,
                        scrollToTopRequest = albumTopRequest,
                        viewModel = viewModel,
                        navController = navController
                    )
                    else -> HubMediaGrid(
                        items = visibleMedia,
                        emptyMessage = if (albumMode == AlbumMode.HEARTS && appliedSearch.isBlank())
                            "还没有红心照片。浏览时点红心，这里就会收好。"
                        else "这里还没有匹配的媒体",
                        scrollToTopRequest = albumTopRequest,
                        edgeFadeStrength = viewModel.hubEdgeFadeStrength,
                        animateGif = viewModel.gifPreviewEnabled || albumMode == AlbumMode.GIFS,
                        videoPreviewMode = viewModel.videoPreviewMode,
                        favoriteMediaUris = viewModel.favoriteMediaUris,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenMedia = openMedia
                    )
                }
            }
            HubBottomBar(
                selected = tab,
                opacity = viewModel.hubBottomBarOpacity,
                wallpaperVisible = wallpaperVisible,
                surfaceOpacity = viewModel.hubSurfaceOpacity
            ) { selected ->
                tab = selected
                selectedTag = null
                heartTrialOpen = false
                drawerOpen = false
                searchOpen = false
                searchText = ""
            }
        }

        if (drawerOpen) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable { drawerOpen = false }
            )
            HubDrawer(
                displayName = viewModel.hubDisplayName,
                avatarUri = viewModel.hubAvatarUri,
                photoCount = allMedia.count { it.mediaType != MediaType.VIDEO },
                catalog = tagCatalog,
                daysUsed = daysUsed,
                activityByDay = activityByDay,
                onTag = { tab = HubTab.TAG; selectedTag = null; searchText = ""; drawerOpen = false },
                onTagSelected = { tag -> tab = HubTab.TAG; selectedTag = tag; searchText = ""; drawerOpen = false },
                onAvatar = { avatarDialogOpen = true },
                onSettings = {
                    drawerOpen = false
                    if (navController.currentBackStackEntry?.destination?.route == "pichub") {
                        navController.navigate("settings")
                    }
                }
            )
        }
        if (avatarDialogOpen) {
            AlertDialog(
                onDismissRequest = { avatarDialogOpen = false },
                title = { Text("个人头像") },
                text = { Text("选择一张本地图片，头像只保存在这台设备的 PicHub 设置中。") },
                confirmButton = { TextButton(onClick = {
                    avatarDialogOpen = false
                    avatarLauncher.launch(arrayOf("image/*"))
                }) { Text("选择图片") } },
                dismissButton = {
                    if (viewModel.hubAvatarUri != null) {
                        TextButton(onClick = { viewModel.updateHubAvatar(null); avatarDialogOpen = false }) {
                            Text("恢复默认")
                        }
                    } else TextButton(onClick = { avatarDialogOpen = false }) { Text("取消") }
                }
            )
        }
        if (searchOpen && tab != HubTab.TAG) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.12f))
                    .clickable { searchOpen = false }
            )
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 54.dp, end = 12.dp).width(260.dp),
                color = HubPaper,
                shape = CutCornerShape(topEnd = 16.dp, bottomStart = 12.dp),
                shadowElevation = 8.dp
            ) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    label = { Text("搜索文件名或路径") },
                    singleLine = true,
                    modifier = Modifier.padding(12.dp).fillMaxWidth()
                )
            }
        }
    }
    }
}

@Composable
private fun HubHeader(
    tab: HubTab,
    albumMode: AlbumMode,
    homeCompact: Boolean,
    onMenu: () -> Unit,
    onSearch: () -> Unit,
    onHomeTitle: () -> Unit,
    onAlbumMode: (AlbumMode) -> Unit
) {
    val ink = LocalHubOnSurface.current
    if (tab == HubTab.HOME) {
        AnimatedContent(targetState = homeCompact, label = "homeHeader") { compact ->
            if (compact) {
                Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onMenu) {
                        Icon(Icons.Default.Menu, "打开侧栏", tint = ink)
                    }
                    Row(Modifier.weight(1f).clickable(onClick = onHomeTitle),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Pic", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
                        Text("H", color = HubAccent, fontSize = 20.sp, fontWeight = FontWeight.Black)
                        Text("ub", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Default.Search, "搜索照片", tint = ink)
                    }
                }
            } else {
                HubHomeMasthead(onMenu = onMenu, onSearch = onSearch, onHomeTitle = onHomeTitle)
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onMenu, modifier = Modifier.clip(CutCornerShape(topEnd = 8.dp,
            bottomStart = 8.dp)).background(HubInk)) {
            Icon(Icons.Default.Menu, "打开侧栏", tint = Color.White)
        }
        if (tab == HubTab.ALBUM) {
            val modes = listOf(
                AlbumMode.FOLDERS to "相册", AlbumMode.PHOTOS to "照片",
                AlbumMode.GIFS to "GIF", AlbumMode.VIDEOS to "视频",
                AlbumMode.HEARTS to "红心"
            )
            Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                modes.forEach { (mode, title) ->
                    Column(
                        modifier = Modifier.clickable { onAlbumMode(mode) }
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = title,
                            color = if (albumMode == mode) HubAccent else ink.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            fontWeight = if (albumMode == mode) FontWeight.Black else FontWeight.Medium
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(Modifier.width(24.dp).height(3.dp)
                            .background(if (albumMode == mode) HubAccent else Color.Transparent))
                    }
                }
            }
        } else {
            Box(Modifier.weight(1f).padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TAG", color = ink, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(7.dp))
                    Box(Modifier.width(21.dp).height(5.dp).background(HubAccent))
                }
            }
        }
        IconButton(onClick = onSearch, modifier = Modifier.clip(CutCornerShape(
            topStart = 10.dp, bottomEnd = 10.dp)).background(HubAccent)) {
            Icon(Icons.Default.Search, "搜索", tint = Color.White)
        }
    }
}

@Composable
private fun HubHomeMasthead(onMenu: () -> Unit, onSearch: () -> Unit, onHomeTitle: () -> Unit) {
    val ink = LocalHubOnSurface.current
    Box(Modifier.fillMaxWidth().height(128.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val ribbon = Path().apply {
                moveTo(0f, size.height * 0.09f)
                lineTo(size.width * 0.54f, size.height * 0.37f)
                lineTo(size.width * 0.15f, size.height * 0.78f)
                lineTo(0f, size.height * 0.59f)
                close()
            }
            drawPath(ribbon, HubAccent)
            val lowerRibbon = Path().apply {
                moveTo(size.width * 0.39f, size.height * 0.92f)
                lineTo(size.width * 0.96f, size.height * 0.43f)
                lineTo(size.width, size.height * 0.70f)
                lineTo(size.width * 0.54f, size.height)
                close()
            }
            drawPath(lowerRibbon, HubAccent)
            repeat(7) { row ->
                repeat(8) { col ->
                    drawCircle(
                        ink.copy(alpha = 0.78f),
                        radius = (1.1f + row * 0.08f).dp.toPx(),
                        center = Offset(
                            size.width * 0.69f + col * 5.dp.toPx(),
                            size.height * 0.54f + row * 5.dp.toPx()
                        )
                    )
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                .width(220.dp).height(76.dp)
                .graphicsLayer(rotationZ = -4f)
                .clip(CutCornerShape(topStart = 15.dp, topEnd = 4.dp,
                    bottomEnd = 17.dp, bottomStart = 4.dp))
                .background(HubInk).clickable(onClick = onHomeTitle),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.graphicsLayer(rotationZ = 2f)) {
                Text("Pic", color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Black)
                Text("H", color = HubAccent, fontSize = 46.sp, fontWeight = FontWeight.Black)
                Text("ub", color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Black)
            }
        }
        IconButton(
            onClick = onMenu,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 30.dp)
                .size(44.dp).clip(CutCornerShape(topEnd = 12.dp, bottomStart = 12.dp))
                .background(HubInk)
        ) { Icon(Icons.Default.Menu, "打开侧栏", tint = Color.White) }
        IconButton(
            onClick = onSearch,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 9.dp, top = 30.dp)
                .size(44.dp).clip(CutCornerShape(topEnd = 9.dp, bottomStart = 9.dp))
                .background(HubInk)
        ) { Icon(Icons.Default.Search, "搜索照片", tint = Color.White) }
        Text("记录喜欢的画面", color = ink, fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = 98.dp, bottom = 4.dp)
                .graphicsLayer(rotationZ = -6f))
    }
}

@Composable
private fun HubBottomBar(
    selected: HubTab,
    opacity: Float,
    wallpaperVisible: Boolean,
    surfaceOpacity: Float,
    onSelect: (HubTab) -> Unit
) {
    val labelColor = if (opacity >= 0.6f || (wallpaperVisible && surfaceOpacity < 0.65f))
        Color.White else HubInk
    Row(
        modifier = Modifier.fillMaxWidth().height(66.dp).background(HubInk.copy(alpha = opacity)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        HubBottomItem("首页", Icons.Default.Home, selected == HubTab.HOME,
            labelColor, opacity, Modifier.weight(1f)) { onSelect(HubTab.HOME) }
        HubBottomItem("Tag", Icons.AutoMirrored.Filled.Label, selected == HubTab.TAG,
            labelColor, opacity, Modifier.weight(1f)) { onSelect(HubTab.TAG) }
        HubBottomItem("相册", Icons.Default.Image, selected == HubTab.ALBUM,
            labelColor, opacity, Modifier.weight(1f)) { onSelect(HubTab.ALBUM) }
    }
}

@Composable
private fun HubBottomItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    labelColor: Color,
    opacity: Float,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val itemColor = if (selected) {
        if (opacity >= 0.5f) Color.White else HubAccent
    } else labelColor
    Box(
        modifier = modifier.fillMaxHeight().clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected && opacity > 0f) {
            Canvas(Modifier.fillMaxSize()) {
                val wedge = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width * 0.81f, 0f)
                    lineTo(size.width, size.height * 0.28f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(wedge, HubAccent.copy(alpha = opacity))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Icon(icon, contentDescription = null, tint = itemColor, modifier = Modifier.size(22.dp))
            Text(label, color = itemColor, fontWeight = FontWeight.Black, fontSize = 12.sp)
        }
    }
}

@Composable
private fun HubHome(
    viewModel: GalleryViewModel,
    dailyPhotos: List<MediaItem>,
    heartPhotos: List<MediaItem>,
    randomPhotos: List<MediaItem>,
    scrollToTopRequest: Int,
    onBrowsingChange: (Boolean) -> Unit,
    edgeFadeStrength: Float,
    favoriteMediaUris: Set<String>,
    onToggleFavorite: (MediaItem) -> Unit,
    animateGif: Boolean,
    videoPreviewMode: VideoPreviewMode,
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    onHeartMode: () -> Unit
) {
    val ink = LocalHubOnSurface.current
    val shuffleSeed = viewModel.homeRandomSeed
    val shuffled = remember(randomPhotos, shuffleSeed) { randomPhotos.shuffled(Random(shuffleSeed)) }
    val heartPreview = remember(heartPhotos, favoriteMediaUris) {
        heartPhotos.firstOrNull { it.contentUri.toString() in favoriteMediaUris }
    }
    val poolFingerprint = remember(randomPhotos) {
        randomPhotos.fold(1125899906842597L) { hash, item -> hash * 31 + item.id }
    }
    val visibleCount = viewModel.homeRandomVisibleCount.coerceAtMost(shuffled.size)
    val visible = remember(shuffled, visibleCount) { shuffled.take(visibleCount) }
    val gridState = rememberLazyStaggeredGridState(
        initialFirstVisibleItemIndex = viewModel.homeRandomScrollIndex,
        initialFirstVisibleItemScrollOffset = viewModel.homeRandomScrollOffset
    )
    val scope = rememberCoroutineScope()
    val edgeFadePx = with(LocalDensity.current) { 72.dp.toPx() }
    val activeFade = animateFloatAsState(
        targetValue = if (gridState.isScrollInProgress) edgeFadeStrength else 0f,
        animationSpec = tween(100),
        label = "homeEdgeFade"
    )
    LaunchedEffect(scrollToTopRequest) {
        if (scrollToTopRequest > 0) {
            gridState.animateScrollToItem(0)
            viewModel.homeRandomScrollIndex = 0
            viewModel.homeRandomScrollOffset = 0
        }
    }
    LaunchedEffect(poolFingerprint) {
        if (viewModel.homeRandomPoolFingerprint != poolFingerprint) {
            viewModel.homeRandomPoolFingerprint = poolFingerprint
            viewModel.homeRandomVisibleCount = minOf(30, shuffled.size)
            viewModel.homeRandomScrollIndex = 0
            viewModel.homeRandomScrollOffset = 0
            gridState.scrollToItem(0)
        }
    }
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                viewModel.homeRandomScrollIndex = index
                viewModel.homeRandomScrollOffset = offset
                onBrowsingChange(index > 0 || offset > 160)
            }
    }
    LaunchedEffect(gridState, shuffled) {
        snapshotFlow {
            (gridState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1) to
                viewModel.homeRandomVisibleCount
        }.collect { (lastVisible, currentCount) ->
                // Observe the changing count too; capturing the first 30 would stop later batches.
                val next = RandomFeedPaging.nextCount(currentCount, shuffled.size, lastVisible)
                if (next != currentCount) viewModel.homeRandomVisibleCount = next
            }
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalItemSpacing = 12.dp
    ) {
        item(span = StaggeredGridItemSpan.FullLine) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(218.dp)) {
                val sideWidth = maxWidth * 0.32f
                val middleWidth = maxWidth * 0.36f
                Canvas(Modifier.fillMaxSize()) {
                    val redSlash = Path().apply {
                        moveTo(size.width * 0.08f, size.height * 0.17f)
                        lineTo(size.width * 0.94f, 0f)
                        lineTo(size.width * 0.98f, size.height * 0.31f)
                        lineTo(size.width * 0.16f, size.height * 0.52f)
                        close()
                    }
                    drawPath(redSlash, HubAccent)
                    val bottomSlash = Path().apply {
                        moveTo(size.width * 0.35f, size.height * 0.82f)
                        lineTo(size.width, size.height * 0.61f)
                        lineTo(size.width, size.height * 0.88f)
                        lineTo(size.width * 0.40f, size.height)
                        close()
                    }
                    drawPath(bottomSlash, HubAccent)
                }
                HubFeatureCard("每日推荐", "01", HubInk, dailyPhotos.firstOrNull(),
                    Modifier.width(sideWidth).height(176.dp).offset(x = 2.dp, y = 24.dp)
                        .graphicsLayer(rotationZ = -3f), dailyPhotos.isNotEmpty()) {
                    val daily = dailyPhotos.shuffled(Random(LocalDate.now().toEpochDay().toInt())).take(30)
                    onOpenMedia(daily, 0)
                }
                HubFeatureCard("随机照片", "03", HubInk, shuffled.firstOrNull(),
                    Modifier.width(sideWidth).height(180.dp)
                        .offset(x = maxWidth - sideWidth - 1.dp, y = 17.dp)
                        .graphicsLayer(rotationZ = 3f), randomPhotos.isNotEmpty(),
                    caption = "换一组") {
                    scope.launch {
                        gridState.scrollToItem(0)
                        viewModel.homeRandomScrollIndex = 0
                        viewModel.homeRandomScrollOffset = 0
                        viewModel.homeRandomVisibleCount = minOf(30, randomPhotos.size)
                        viewModel.homeRandomSeed = Random.nextInt()
                    }
                }
                HubFeatureCard("心动模式", "02", HubAccent, heartPreview,
                    Modifier.width(middleWidth).height(190.dp)
                        .offset(x = sideWidth - 2.dp, y = 8.dp)
                        .graphicsLayer(rotationZ = 2f), true,
                    caption = "相似待验证", onClick = onHeartMode)
            }
        }
        item(span = StaggeredGridItemSpan.FullLine) {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.width(17.dp).height(4.dp).background(HubAccent))
                Text("随机浏览 · 每次载入 30 张", color = ink,
                    fontSize = 11.sp, fontWeight = FontWeight.Black)
            }
        }
        itemsIndexed(visible, key = { _, item -> "random:${item.mediaType}:${item.id}" }) { index, item ->
            HubMediaTile(item, animateGif, videoPreviewMode,
                modifier = Modifier.fadeAtGridEdges(gridState, index + 2, edgeFadePx, activeFade),
                isFavorite = item.contentUri.toString() in favoriteMediaUris,
                onToggleFavorite = { onToggleFavorite(item) },
                onOpen = { onOpenMedia(shuffled, index) })
        }
        item(span = StaggeredGridItemSpan.FullLine) {
            Text(
                if (shuffled.isEmpty()) "来源相册中没有可浏览的照片"
                else if (visibleCount < shuffled.size) "继续上滑，载入下 30 张"
                else "已看完当前来源的 ${shuffled.size} 张照片 · 点上方卡片换一组",
                color = ink.copy(alpha = 0.72f), fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            )
        }
    }
}

@Composable
private fun HubFeatureCard(
    title: String,
    number: String,
    color: Color,
    preview: MediaItem?,
    modifier: Modifier,
    enabled: Boolean,
    caption: String = "30 张",
    onClick: () -> Unit
) {
    val cardShape = CutCornerShape(topEnd = 16.dp, bottomStart = 11.dp)
    Box(
        modifier = modifier.clip(cardShape)
            .background(color)
            .border(2.dp, HubPaper, cardShape)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(Modifier.fillMaxSize().padding(4.dp)) {
            Box(Modifier.fillMaxWidth().weight(1f).clip(CutCornerShape(topEnd = 10.dp))
                .background(HubMuted)) {
                if (preview != null) {
                    GridImageThumb(preview, title, modifier = Modifier.fillMaxSize())
                } else if (title == "心动模式") {
                    Icon(Icons.Default.Favorite, contentDescription = null,
                        modifier = Modifier.align(Alignment.Center).size(42.dp),
                        tint = HubAccent.copy(alpha = 0.7f))
                }
                Text(number, color = Color.White, fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.align(Alignment.TopStart)
                        .background(color.copy(alpha = 0.94f))
                        .padding(horizontal = 6.dp, vertical = 3.dp))
            }
            Row(Modifier.fillMaxWidth().height(45.dp).padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.Black, maxLines = 1)
                    Text(if (enabled) caption else "暂无图片", color = Color.White.copy(alpha = 0.84f),
                        fontSize = 9.sp, maxLines = 1)
                }
                Box(Modifier.size(25.dp).clip(CircleShape).background(Color.White),
                    contentAlignment = Alignment.Center) {
                    Text("→", color = color, fontSize = 18.sp, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HubMediaGrid(
    items: List<MediaItem>,
    emptyMessage: String,
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    scrollToTopRequest: Int = 0,
    edgeFadeStrength: Float = 0f,
    animateGif: Boolean = false,
    videoPreviewMode: VideoPreviewMode = VideoPreviewMode.OFF,
    favoriteMediaUris: Set<String> = emptySet(),
    onToggleFavorite: (MediaItem) -> Unit = {}
) {
    if (items.isEmpty()) {
        HubMessage(emptyMessage)
        return
    }
    val gridState = rememberLazyStaggeredGridState()
    val edgeFadePx = with(LocalDensity.current) { 72.dp.toPx() }
    val activeFade = animateFloatAsState(
        targetValue = if (gridState.isScrollInProgress) edgeFadeStrength else 0f,
        animationSpec = tween(100),
        label = "mediaEdgeFade"
    )
    LaunchedEffect(scrollToTopRequest) {
        if (scrollToTopRequest > 0) gridState.animateScrollToItem(0)
    }
    LaunchedEffect(items) {
        gridState.scrollToItem(0)
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalItemSpacing = 12.dp
    ) {
        itemsIndexed(items, key = { _, item -> "${item.mediaType}:${item.id}" }) { index, item ->
            HubMediaTile(item, animateGif, videoPreviewMode,
                modifier = Modifier.fadeAtGridEdges(gridState, index, edgeFadePx, activeFade),
                isFavorite = item.contentUri.toString() in favoriteMediaUris,
                onToggleFavorite = { onToggleFavorite(item) },
                onOpen = { onOpenMedia(items, index) })
        }
    }
}

/** 用局部透明度蒙版把照片边缘融进背景，照片主体不会整体变淡。 */
private fun Modifier.fadeAtGridEdges(
    gridState: LazyStaggeredGridState,
    itemIndex: Int,
    fadeDistancePx: Float,
    fadeStrength: State<Float>
): Modifier = graphicsLayer {
    compositingStrategy = if (fadeStrength.value > 0.001f) CompositingStrategy.Offscreen
    else CompositingStrategy.Auto
}.drawWithContent {
    drawContent()
    val strength = fadeStrength.value
    if (strength <= 0.001f) return@drawWithContent
    val layout = gridState.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == itemIndex }
        ?: return@drawWithContent
    if (size.height <= 0f) return@drawWithContent

    val itemTop = item.offset.y.toFloat()
    val viewportTop = layout.viewportStartOffset.toFloat()
    val viewportBottom = layout.viewportEndOffset.toFloat()
    val stopsY = listOf(
        0f, size.height,
        viewportTop - itemTop,
        viewportTop + fadeDistancePx - itemTop,
        viewportBottom - fadeDistancePx - itemTop,
        viewportBottom - itemTop
    ).filter { it in 0f..size.height }.distinct().sorted()
    val stops = stopsY.map { localY ->
        val screenY = itemTop + localY
        val distanceFromTop = (screenY - viewportTop) / fadeDistancePx
        val distanceFromBottom = (viewportBottom - screenY) / fadeDistancePx
        val edgeAlpha = minOf(distanceFromTop, distanceFromBottom).coerceIn(0f, 1f)
        localY / size.height to Color.White.copy(alpha = 1f - strength * (1f - edgeAlpha))
    }
    drawRect(
        brush = Brush.verticalGradient(*stops.toTypedArray(), startY = 0f, endY = size.height),
        blendMode = BlendMode.DstIn
    )
}

@Composable
private fun HubMediaTile(
    item: MediaItem,
    animateGif: Boolean,
    videoPreviewMode: VideoPreviewMode,
    modifier: Modifier = Modifier,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOpen: () -> Unit
) {
    val density = LocalDensity.current
    val ratio = if (item.width > 0 && item.height > 0) {
        (item.width.toFloat() / item.height).coerceIn(0.65f, 1.5f)
    } else 1f
    var showHeart by remember(item.contentUri) { mutableStateOf(false) }
    var revealKey by remember(item.contentUri) { mutableIntStateOf(0) }
    LaunchedEffect(revealKey) {
        if (revealKey > 0) {
            delay(4000)
            showHeart = false
        }
    }
    Box(
        modifier = modifier.fillMaxWidth().aspectRatio(ratio)
            .clip(RoundedCornerShape(8.dp)).background(HubMuted)
    ) {
        GridImageThumb(
            mediaItem = item,
            contentDescription = item.name,
            animateGif = animateGif,
            videoPreviewMode = videoPreviewMode,
            modifier = Modifier.fillMaxSize().pointerInput(item.contentUri) {
                val cornerHeight = with(density) { 96.dp.toPx() }
                fun isHeartCorner(x: Float, y: Float): Boolean =
                    x >= size.width * 0.6f && y <= cornerHeight
                detectTapGestures(
                    onPress = { offset ->
                        if (isHeartCorner(offset.x, offset.y)) {
                            showHeart = true
                            revealKey++
                        }
                        tryAwaitRelease()
                    },
                    onTap = { offset ->
                        if (isHeartCorner(offset.x, offset.y)) {
                            showHeart = true
                            revealKey++
                        } else onOpen()
                    }
                )
            }
        )
        if (showHeart || isFavorite) {
            IconButton(
                onClick = {
                    onToggleFavorite()
                    showHeart = false
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(42.dp)
                    .clip(CircleShape).background(HubInk.copy(alpha = 0.78f))
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isFavorite) "取消红心" else "加入红心",
                    tint = if (isFavorite) HubAccent else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HubFolders(
    albums: Map<String, Map<String, List<MediaItem>>>,
    query: String,
    scrollToTopRequest: Int,
    viewModel: GalleryViewModel,
    navController: NavHostController
) {
    val ink = LocalHubOnSurface.current
    var coverPickerAlbum by remember { mutableStateOf<String?>(null) }
    val allFolders = remember(albums) {
        albums.mapNotNull { (name, subAlbums) ->
            val media = subAlbums.values.flatten()
            if (media.isEmpty()) null
            else Triple(name, media.size, media.maxByOrNull { it.dateAdded }!!)
        }.sortedByDescending { it.third.dateAdded }
    }
    var folders by remember(allFolders) { mutableStateOf(allFolders) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(allFolders, query) {
        folders = if (query.isBlank()) allFolders else withContext(Dispatchers.Default) {
            allFolders.filter { (name, _, _) ->
                name.contains(query, ignoreCase = true) ||
                    albums[name].orEmpty().values.any { group ->
                        group.any { item ->
                            item.name.contains(query, ignoreCase = true) ||
                                item.path.contains(query, ignoreCase = true)
                        }
                    }
            }
        }
        gridState.scrollToItem(0)
    }
    LaunchedEffect(scrollToTopRequest) {
        if (scrollToTopRequest > 0) gridState.animateScrollToItem(0)
    }
    if (folders.isEmpty()) {
        HubMessage("这里还没有匹配的相册")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(viewModel.gridColumns),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(viewModel.gridSpacingDp.dp),
        horizontalArrangement = Arrangement.spacedBy(viewModel.gridSpacingDp.dp),
        verticalArrangement = Arrangement.spacedBy(viewModel.gridSpacingDp.dp)
    ) {
        items(folders, key = { it.first }) { (name, count, cover) ->
            val subAlbums = albums[name].orEmpty()
            val finalCover = viewModel.resolveAlbumCover(subAlbums, name) ?: cover
            Column(modifier = Modifier.combinedClickable(
                onClick = {
                    viewModel.currentTopAlbumName = name
                    if (subAlbums.size == 1) {
                        viewModel.currentSubAlbumName = subAlbums.keys.first()
                        navController.navigate("album_detail")
                    } else {
                        navController.navigate("sub_album_list")
                    }
                },
                onLongClick = if (viewModel.customCoverEnabled) ({ coverPickerAlbum = name }) else null
            )) {
                Box(Modifier.fillMaxWidth().aspectRatio(0.9f).clip(RoundedCornerShape(4.dp)).background(HubMuted)) {
                    GridImageThumb(
                        mediaItem = finalCover,
                        contentDescription = name,
                        modifier = Modifier.fillMaxSize().then(
                            if (viewModel.coverBlurRadiusPx > 0) Modifier.blur(viewModel.coverBlurRadiusPx.dp)
                            else Modifier
                        ),
                        animateGif = viewModel.gifPreviewEnabled,
                        videoPreviewMode = viewModel.videoPreviewMode
                    )
                }
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, color = ink)
                Text("$count 张", fontSize = 12.sp, color = ink.copy(alpha = 0.75f))
            }
        }
    }
    coverPickerAlbum?.let { albumName ->
        CoverPickerDialog(
            albumKey = albumName,
            images = albums[albumName].orEmpty().values.flatten(),
            currentUri = viewModel.customCovers[albumName],
            onSelect = { item -> viewModel.setAlbumCover(albumName, item.contentUri.toString()); coverPickerAlbum = null },
            onClear = { viewModel.clearAlbumCover(albumName); coverPickerAlbum = null },
            onDismiss = { coverPickerAlbum = null }
        )
    }
}

@Composable
internal fun HubTagScreen(
    items: List<MediaItem>,
    catalog: PhotoTagCatalog,
    recentTags: List<String>,
    tagsByPath: Map<String, Set<String>>,
    query: String,
    selectedTag: String?,
    onSelectTag: (String?) -> Unit,
    animateGif: Boolean,
    videoPreviewMode: VideoPreviewMode,
    edgeFadeStrength: Float,
    favoriteMediaUris: Set<String>,
    onToggleFavorite: (MediaItem) -> Unit,
    onOpenMedia: (List<MediaItem>, Int) -> Unit
) {
    val ink = LocalHubOnSurface.current
    if (selectedTag != null) {
        val matches = remember(items, selectedTag, tagsByPath) {
            items.filter { selectedTag in tagsByPath[it.path].orEmpty() }
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().background(HubInk),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onSelectTag(null) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回标签",
                        tint = Color.White)
                }
                Text(selectedTag.replace('_', ' '), color = Color.White,
                    fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                Box(Modifier.width(7.dp).height(48.dp).background(HubAccent))
            }
            Box(Modifier.weight(1f)) {
                HubMediaGrid(matches, "这个标签暂时没有可查看的图片", onOpenMedia,
                    animateGif = animateGif, videoPreviewMode = videoPreviewMode,
                    edgeFadeStrength = edgeFadeStrength,
                    favoriteMediaUris = favoriteMediaUris, onToggleFavorite = onToggleFavorite)
            }
        }
        return
    }
    val tagCounts = catalog.counts
    val tags = remember(catalog, query) { catalog.matches(query) }
    val recent = remember(recentTags, tagCounts) {
        recentTags.filter { it in tagCounts }
    }
    if (tags.isEmpty()) {
        HubMessage(if (query.isBlank()) "还没有 Tag。打开照片向上滑动，可以为它添加。" else "没有匹配的 Tag")
        return
    }
    val list = rememberLazyListState()
    LaunchedEffect(query, recent.firstOrNull()) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 12.dp,
        vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (query.isBlank() && recent.isNotEmpty()) item {
            Text("最近添加", color = ink, fontWeight = FontWeight.Black, fontSize = 16.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            val strip = rememberLazyListState()
            LaunchedEffect(recent.first()) { strip.scrollToItem(0) }
            LazyRow(state = strip, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recent.size, key = { recent[it] }) { index ->
                    val tag = recent[index]
                    Row(Modifier.height(46.dp).widthIn(max = 230.dp).clip(RoundedCornerShape(50))
                        .background(if (index == 0) HubAccent else HubInk)
                        .clickable { onSelectTag(tag) }.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(tag.replace('_', ' '), fontSize = 13.sp, color = Color.White,
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        Text("  ${tagCounts.getValue(tag)} 张", fontSize = 11.sp, color = HubAccentSoft)
                    }
                }
            }
        }
        if (query.isBlank()) item {
            Text("用 Tag 快速找到灵感", color = ink, fontSize = 16.sp,
                fontWeight = FontWeight.Black, modifier = Modifier.padding(4.dp))
            Text("文件名识别与手动添加 · 点气泡查看图片", color = ink.copy(alpha = 0.65f),
                fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, bottom = 5.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().height(350.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val slash = Path().apply {
                        moveTo(size.width * 0.32f, size.height * 0.34f)
                        lineTo(size.width * 0.86f, size.height * 0.22f)
                        lineTo(size.width * 0.87f, size.height * 0.28f)
                        lineTo(size.width * 0.28f, size.height * 0.43f)
                        close()
                    }
                    drawPath(slash, HubAccent)
                    repeat(6) { row -> repeat(5) { col ->
                        drawCircle(HubInk.copy(alpha = 0.7f), radius = 1.1.dp.toPx(),
                            center = Offset(size.width * 0.86f + col * 5.dp.toPx(),
                                size.height * 0.45f + row * 5.dp.toPx()))
                    } }
                }
                val positions = listOf(
                    Triple(0.31f, 0.29f, 116.dp), Triple(0.04f, 0.20f, 94.dp),
                    Triple(0.73f, 0.04f, 82.dp), Triple(0.74f, 0.53f, 80.dp),
                    Triple(0.11f, 0.73f, 78.dp), Triple(0.44f, 0.01f, 56.dp),
                    Triple(0.03f, 0.52f, 56.dp), Triple(0.57f, 0.78f, 58.dp),
                    Triple(0.84f, 0.84f, 48.dp)
                )
                tags.take(9).forEachIndexed { index, tag ->
                    val (x, y, size) = positions[index]
                    HubFeaturedTagBubble(tag, tagCounts.getValue(tag), size,
                        if (index == 0) HubAccent else if (index < 5) HubInk else HubMuted,
                        Modifier.offset(x = maxWidth * x, y = 350.dp * y)) {
                        onSelectTag(tag)
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(5.dp).height(20.dp).background(HubAccent))
                Text(if (query.isBlank()) "全部标签" else "搜索结果", color = ink, fontSize = 18.sp,
                    fontWeight = FontWeight.Black)
                Text("${tags.size} 个", color = ink.copy(alpha = 0.7f), fontSize = 12.sp)
            }
        }
        items(count = (tags.size + 2) / 3) { rowIndex ->
            val start = rowIndex * 3
            val row = tags.subList(start, minOf(start + 3, tags.size))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tag ->
                    Column(Modifier.weight(1f).height(54.dp)
                        .clip(CutCornerShape(topEnd = 9.dp, bottomStart = 8.dp))
                        .background(HubInk).clickable { onSelectTag(tag) }
                        .padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Text(tag.replace('_', ' '), color = Color.White,
                            fontWeight = FontWeight.Bold, fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${tagCounts.getValue(tag)} 张", color = HubAccentSoft, fontSize = 10.sp)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun HubFeaturedTagBubble(
    label: String,
    count: Int,
    size: androidx.compose.ui.unit.Dp,
    fill: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val pale = fill == HubMuted
    Box(modifier.size(size).clip(CircleShape).background(fill)
        .border(2.dp, if (pale) HubPaper else Color.White, CircleShape)
        .clickable(onClick = onClick).padding(5.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label.replace('_', ' '), color = if (pale) HubInk else Color.White,
                fontWeight = FontWeight.Black, fontSize = if (size >= 78.dp) 13.sp else 10.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center)
            if (size >= 78.dp) {
                Text("$count 张", color = if (pale) HubInk else Color.White,
                    fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun HubDrawer(
    displayName: String,
    avatarUri: String?,
    photoCount: Int,
    catalog: PhotoTagCatalog?,
    daysUsed: Long,
    activityByDay: Map<LocalDate, Int>,
    onTag: () -> Unit,
    onTagSelected: (String) -> Unit,
    onAvatar: () -> Unit,
    onSettings: () -> Unit
) {
    val topTags = catalog?.popular.orEmpty().take(9)
    val today = LocalDate.now()
    Column(
        modifier = Modifier.fillMaxHeight().width(280.dp).background(HubInk)
            .statusBarsPadding().verticalScroll(rememberScrollState()).padding(14.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(186.dp)
            .clip(CutCornerShape(topEnd = 28.dp, bottomStart = 20.dp))
            .background(Color(0xFF111115))) {
            Canvas(Modifier.fillMaxSize()) {
                val slash = Path().apply {
                    moveTo(size.width * 0.68f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height * 0.32f)
                    lineTo(size.width * 0.84f, size.height * 0.22f)
                    close()
                }
                drawPath(slash, HubAccent)
                repeat(5) { row -> repeat(5) { col ->
                    drawCircle(Color.White.copy(alpha = 0.45f), radius = 1.dp.toPx(),
                        center = Offset(size.width * 0.74f + col * 5.dp.toPx(),
                            size.height * 0.51f + row * 5.dp.toPx()))
                } }
            }
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Text("PIC / HUB    PERSONAL ARCHIVE", color = HubAccentSoft,
                    fontSize = 9.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(58.dp).clip(CircleShape).background(HubAccent)
                        .border(3.dp, Color.White, CircleShape).clickable(onClick = onAvatar),
                        contentAlignment = Alignment.Center) {
                        if (avatarUri != null) {
                            AsyncImage(model = avatarUri, contentDescription = "更换头像",
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Text("P", color = Color.White, fontSize = 32.sp,
                                fontWeight = FontWeight.Black)
                        }
                    }
                    Text(displayName.ifBlank { "User" }, fontSize = 26.sp,
                        fontWeight = FontWeight.Black, color = Color.White,
                        modifier = Modifier.weight(1f).padding(start = 10.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "设置", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(HubAccent))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column { Text("$photoCount", color = Color.White, fontWeight = FontWeight.Black);
                        Text("照片", color = HubAccentSoft, fontSize = 11.sp) }
                    Column { Text("${catalog?.counts?.size ?: 0}", color = Color.White, fontWeight = FontWeight.Black);
                        Text("Tag", color = HubAccentSoft, fontSize = 11.sp) }
                    Column { Text("$daysUsed", color = Color.White, fontWeight = FontWeight.Black);
                        Text("天", color = HubAccentSoft, fontSize = 11.sp) }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        HubActivityCalendar(today, activityByDay)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().clickable(onClick = onTag).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("我的 Tag", fontSize = 21.sp, fontWeight = FontWeight.Black,
                color = Color.White, modifier = Modifier.weight(1f))
            Text("→", fontSize = 23.sp, fontWeight = FontWeight.Black, color = HubAccent)
        }
        topTags.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tag ->
                    Box(Modifier.weight(1f).height(38.dp)
                        .clip(CutCornerShape(topEnd = 10.dp, bottomStart = 8.dp))
                        .background(HubPaper).clickable { onTagSelected(tag) }
                        .padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Text(tag.replace('_', ' '), color = HubInk,
                            fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
        }
        if (topTags.isEmpty()) {
            Text("查看照片时可上滑添加 Tag", fontSize = 12.sp,
                color = Color.White)
        }
    }
}

@Composable
private fun HubActivityCalendar(today: LocalDate, activityByDay: Map<LocalDate, Int>) {
    val currentMonth = YearMonth.from(today)
    val months = remember(today, activityByDay) {
        val firstMonth = YearMonth.from(activityByDay.keys.minOrNull() ?: today)
        val count = java.time.temporal.ChronoUnit.MONTHS.between(firstMonth, currentMonth)
            .toInt().coerceAtLeast(0)
        (0..count).map { firstMonth.plusMonths(it.toLong()) }
    }
    val pagerState = key(months.first(), months.size) {
        rememberPagerState(initialPage = months.lastIndex, pageCount = { months.size })
    }
    val scope = rememberCoroutineScope()
    val month = months[pagerState.currentPage]
    val highestCount = activityByDay.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    var selectedDay by remember { mutableStateOf<LocalDate?>(today) }
    LaunchedEffect(pagerState.currentPage) {
        selectedDay = if (month == currentMonth) today else null
    }
    Column(Modifier.fillMaxWidth()
        .clip(CutCornerShape(topEnd = 14.dp, bottomStart = 14.dp))
        .background(HubPaper).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${month.year} 年 ${month.monthValue} 月", color = HubInk,
                fontWeight = FontWeight.Black, fontSize = 17.sp,
                modifier = Modifier.weight(1f))
            IconButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                enabled = pagerState.currentPage > 0, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "上个月", tint = HubInk)
            }
            IconButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                enabled = pagerState.currentPage < months.lastIndex, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ChevronRight, contentDescription = "下个月", tint = HubInk)
            }
        }
        val picked = selectedDay?.takeIf { YearMonth.from(it) == month }
        val monthTotal = activityByDay.entries.sumOf { (day, count) ->
            if (YearMonth.from(day) == month) count else 0
        }
        Text(if (picked != null) "${picked.monthValue} 月 ${picked.dayOfMonth} 日 · ${activityByDay[picked] ?: 0} 张"
            else "本月加入 $monthTotal 张 · 左右滑动切换月份",
            color = HubAccent, fontSize = 12.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                Box(Modifier.weight(1f).height(21.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = HubInk.copy(alpha = 0.65f), fontSize = 10.sp)
                }
            }
        }
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth().height(201.dp)) { page ->
            val pageMonth = months[page]
            val offset = pageMonth.atDay(1).dayOfWeek.value - 1
            Column {
                repeat(6) { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(7) { weekday ->
                            val number = week * 7 + weekday - offset + 1
                            if (number !in 1..pageMonth.lengthOfMonth()) {
                                Spacer(Modifier.weight(1f).height(30.dp))
                            } else {
                                val day = pageMonth.atDay(number)
                                val enabled = day <= today
                                val count = activityByDay[day] ?: 0
                                val intensity = if (count == 0) 0f else
                                    (kotlin.math.ln((count + 1).toDouble()) /
                                        kotlin.math.ln((highestCount + 1).toDouble())).toFloat()
                                val fill = when {
                                    !enabled -> HubMuted.copy(alpha = 0.38f)
                                    count == 0 -> HubMuted.copy(alpha = 0.7f)
                                    else -> lerp(HubAccentSoft, Color(0xFFAF1D30), intensity)
                                }
                                Box(Modifier.weight(1f).height(30.dp)
                                    .clip(RoundedCornerShape(5.dp)).background(fill)
                                    .then(if (day == selectedDay) Modifier.border(1.5.dp, HubInk,
                                        RoundedCornerShape(5.dp)) else Modifier)
                                    .clickable(enabled = enabled) { selectedDay = day },
                                    contentAlignment = Alignment.Center) {
                                    Text("$number", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                        color = if (!enabled) HubInk.copy(alpha = 0.32f)
                                        else if (intensity >= 0.8f) Color.White else HubInk)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                }
            }
        }
        Text("浅色少 · 红色多 · 黑框为选中日期", color = HubInk.copy(alpha = 0.7f),
            fontSize = 10.sp)
    }
}

@Composable
private fun HubMessage(message: String, onAction: (() -> Unit)? = null) {
    val ink = LocalHubOnSurface.current
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(message, color = ink)
        if (onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text("授予权限") }
        }
    }
}
