package com.example.localgallery

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.random.Random

// 🌟 首页媒体类型筛选
enum class MediaFilter { ALL, IMAGES, GIF, VIDEO }

enum class DiscoveryMode(val preferenceKey: String) {
    DAILY("discovery_excluded_daily_albums"),
    RANDOM("discovery_excluded_random_albums"),
    HEART("discovery_excluded_heart_albums")
}

/**
 * 🌟 状态大管家 (ViewModel)
 */
class GalleryViewModel : ViewModel() {
    companion object {
        const val ALL_SUB_ALBUMS = "__all_sub_albums__"
    }

    // Only the current heart-mode sample is kept in memory, so returning from the viewer
    // does not reshuffle results. Never persisted alongside favorite data or album rules.
    var heartTrialResult by mutableStateOf<HeartTrialResult?>(null)

    // Keep the home discovery session stable when the full-screen viewer is opened.
    var homeRandomSeed by mutableIntStateOf(Random.nextInt())
    var homeRandomVisibleCount by mutableIntStateOf(30)
    // Scroll coordinates are updated on every gesture frame and need no recomposition.
    var homeRandomScrollIndex = 0
    var homeRandomScrollOffset = 0
    var homeRandomPoolFingerprint: Long? = null
    
    // 所有的相册数据字典 (TopLevel -> SubLevel -> Images)
    var categorizedImages by mutableStateOf<Map<String, Map<String, List<MediaItem>>>>(emptyMap())
        private set

    // 🌟 首页当前媒体类型筛选
    var mediaFilter by mutableStateOf(MediaFilter.ALL)
        private set

    // 🌟 平铺媒体列表 (非 ALL 筛选模式下使用，按时间倒序)
    var flatMediaItems by mutableStateOf<List<MediaItem>>(emptyList())
        private set

    // 🌟 全屏翻页器的数据源 (由点击来源决定：相册平铺 or 筛选平铺)
    var pagerList by mutableStateOf<List<MediaItem>>(emptyList())
        private set

    // 是否正在加载中
    var isLoading by mutableStateOf(true)
        private set

    // 🌟 新增：追踪上次扫描的元数据，用于极速判定是否需要刷新
    private var lastScanMetadata: ImageMetadata? = null
    private var lastRuleCount: Int = -1


    // 记录当前点击进入的是哪个大相册
    var currentTopAlbumName by mutableStateOf("")
    
    // 记录当前点击进入的是哪个子相册
    var currentSubAlbumName by mutableStateOf("")

    // 记录当前点击的是相册里的第几张图片 (用于全屏左右滑动定位)
    var currentInitialIndex by mutableStateOf(0)
    
    // 记录当前查看的图片 ID，方便跨相册全屏无缝滑动
    var currentImageId by mutableStateOf(-1L)
        private set

    // 基础分类结果 (用于写快照缓存)
    private var baseCategorizedImages: Map<String, Map<String, List<MediaItem>>>? = null

    // 自定义壁纸 URI
    var customWallpaperUri by mutableStateOf<String?>(null)
        private set

    // 新主界面的个人显示与背景；红心记录只保存在应用私有设置中。
    var hubDisplayName by mutableStateOf("User")
        private set
    var hubAvatarUri by mutableStateOf<String?>(null)
        private set
    var hubSurfaceOpacity by mutableStateOf(0.82f)
        private set
    var hubBottomBarOpacity by mutableStateOf(0.86f)
        private set
    var hubEdgeFadeStrength by mutableStateOf(0.75f)
        private set
    var excludedDiscoveryAlbums by mutableStateOf<Map<DiscoveryMode, Set<String>>>(emptyMap())
        private set
    var favoriteMediaUris by mutableStateOf<Set<String>>(emptySet())
        private set
    var photoTagOverrides by mutableStateOf<Map<String, Map<String, Boolean>>>(emptyMap())
        private set
    internal var popularPhotoTags by mutableStateOf<List<String>>(emptyList())
    internal var recentPhotoTags by mutableStateOf<List<String>>(emptyList())
        private set
    internal var wdPhotoTags by mutableStateOf<Map<Long, List<String>>>(emptyMap())
    internal var wdTagRevision by mutableStateOf(0)
    private var photoTagOverridesLoaded = false
    private val photoTagWriteMutex = Mutex()

    // 🌟 设置：是否开启动图预览 (网格里直接播放 GIF，不点开也动)
    var gifPreviewEnabled by mutableStateOf(false)
        private set

    // 🌟 设置：视频预览模式 (OFF / PLAYER / FRAMES / MIXED)
    var videoPreviewMode by mutableStateOf(VideoPreviewMode.OFF)
        private set

    // 🌟 设置：相册幻灯片 (相册页闲置后全屏随机轮播图片)
    var albumSlideshowEnabled by mutableStateOf(false)
        private set

    // 🌟 设置：相册幻灯片闲置触发时长 (秒)，默认 20 秒
    var albumSlideshowDelaySec by mutableStateOf(20)
        private set

    // 🌟 设置：相册幻灯片单图停顿时长 (秒)，默认 5 秒
    var albumSlideshowIntervalSec by mutableStateOf(5)
        private set

    // 🌟 设置：相册幻灯片背景模糊度 (px)，默认 40
    var albumSlideshowBlurPx by mutableStateOf(40)
        private set

    // 🌟 设置：全屏查看图片时用模糊背景填充未覆盖区域，默认开启
    var pagerBlurEnabled by mutableStateOf(true)
        private set

    // 🌟 设置：相册封面自定义 (首页长按相册 / 相册详情页长按图片即可设封面)
    var customCoverEnabled by mutableStateOf(false)
        private set

    // 🌟 设置：首页相册封面磨砂模糊度 (px)，默认 20
    var coverBlurRadiusPx by mutableStateOf(20)
        private set

    // 🌟 设置：首页网格列数 (2~5)，默认 3
    var gridColumns by mutableStateOf(3)
        private set

    // 🌟 设置：首页网格间距 (dp)，默认 8
    var gridSpacingDp by mutableStateOf(8)
        private set

    // 🌟 设置：首页文件树查看模式 (按相册名树形分组)
    var fileTreeMode by mutableStateOf(false)
        private set

    // 自定义封面映射 (相册Key -> 封面图片 contentUri 字符串)，持久化到 SharedPreferences
    var customCovers by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    // 搜索关键词
    var searchQuery by mutableStateOf("")
        private set // 设为私有，通过方法更新以触发异步搜索

    // 🌟 用于 UI 展示的已过滤相册 (避免在 UI 线程直接计算)
    var displayedImages by mutableStateOf<Map<String, Map<String, List<MediaItem>>>>(emptyMap())
        private set

    private var searchJob: kotlinx.coroutines.Job? = null

    // 🌟 高性能异步防抖搜索算法
    fun updateSearchQuery(query: String) {
        searchQuery = query
        searchJob?.cancel() // 如果用户还在疯狂打字，取消上一次还没执行的搜索
        
        searchJob = viewModelScope.launch(Dispatchers.Default) { // 强制在后台 CPU 线程执行，绝不卡顿 UI！
            if (query.isNotEmpty()) {
                kotlinx.coroutines.delay(300) // 防抖：等用户停手 300 毫秒后再搜
            }
            recomputeDisplay()
        }
    }

    // 🌟 切换首页媒体类型筛选 (全部 / 图片 / GIF / 视频)
    fun updateMediaFilter(filter: MediaFilter) {
        if (mediaFilter == filter) return
        mediaFilter = filter
        viewModelScope.launch(Dispatchers.Default) {
            recomputeDisplay()
        }
    }

    // 🌟 打开全屏翻页器：记录数据源与初始定位
    fun openPager(items: List<MediaItem>, initialIndex: Int, initialItemId: Long) {
        pagerList = items
        currentInitialIndex = initialIndex
        currentImageId = initialItemId
    }

    private var analysisStore: PhotoAnalysisStore? = null

    internal fun photoAnalysisStore(context: Context): PhotoAnalysisStore =
        analysisStore ?: PhotoAnalysisStore(context.applicationContext, viewModelScope).also { analysisStore = it }

    // 🌟 根据当前筛选 + 搜索词统一重建展示数据 (在后台线程调用)
    private fun recomputeDisplay() {
        val lowerQuery = searchQuery.lowercase()
        if (mediaFilter == MediaFilter.ALL) {
            if (lowerQuery.isEmpty()) {
                displayedImages = categorizedImages
                return
            }

            val result = mutableMapOf<String, Map<String, List<MediaItem>>>()

            for ((top, subs) in categorizedImages) {
                val topMatch = top.lowercase().contains(lowerQuery)
                val matchingSubs = mutableMapOf<String, List<MediaItem>>()

                for ((sub, imgs) in subs) {
                    // 🌟 核心提速 (Early Exit / 短路机制)：
                    // 如果相册名字（主相册或子相册）已经命中了搜索词，就说明这个相册是用户想找的，
                    // 直接把整个相册端过去即可！绝不再去遍历它里面那成百上千张图片的路径！(计算量砍掉 90%)
                    if (topMatch || sub.lowercase().contains(lowerQuery)) {
                        matchingSubs[sub] = imgs
                    } else {
                        // 只有当相册名没命中时，才深入到图片路径里去大海捞针
                        val matchingImgs = imgs.filter { 
                            it.path.lowercase().contains(lowerQuery) || it.name.lowercase().contains(lowerQuery) 
                        }
                        if (matchingImgs.isNotEmpty()) {
                            matchingSubs[sub] = matchingImgs
                        }
                    }
                }
                if (matchingSubs.isNotEmpty()) {
                    result[top] = matchingSubs
                }
            }

            displayedImages = result
        } else {
            flatMediaItems = buildFlatList(mediaFilter, lowerQuery)
        }
    }

    // 🌟 平铺列表构建：按媒体类型过滤 + 名称/路径模糊搜索 + 时间倒序
    private fun buildFlatList(filter: MediaFilter, lowerQuery: String): List<MediaItem> {
        val all = categorizedImages.values.flatMap { it.values }.flatten()
        return all.filter { item ->
            val typeOk = when (filter) {
                MediaFilter.IMAGES -> item.mediaType == MediaType.IMAGE
                MediaFilter.GIF -> item.mediaType == MediaType.GIF
                MediaFilter.VIDEO -> item.mediaType == MediaType.VIDEO
                MediaFilter.ALL -> true
            }
            typeOk && (lowerQuery.isEmpty() ||
                    item.name.lowercase().contains(lowerQuery) ||
                    item.path.lowercase().contains(lowerQuery))
        }.sortedByDescending { it.dateAdded }
    }

    // 🌟 categorizedImages 更新后，若当前处于筛选模式则同步重建平铺列表
    private fun refreshFlatItemsIfNeeded() {
        if (mediaFilter != MediaFilter.ALL) {
            flatMediaItems = buildFlatList(mediaFilter, searchQuery.lowercase())
        }
    }

    // 标记是否已经扫描过，防止重复扫描
    private var hasLoaded = false

    private suspend fun classifyImages(context: Context): Map<String, Map<String, List<MediaItem>>> {
        val base = loadAlbumIndex(context)
        baseCategorizedImages = base
        return base
    }

    fun loadImagesIfNeeded(context: Context) {
        if (hasLoaded) return // 内存中已有最新数据，直接返回
        
        viewModelScope.launch {
            val cacheFile = File(context.cacheDir, "gallery_snapshot_v4.json")
            var hasDiskCache = false

            // 1. 尝试从本地磁盘极速加载缓存
            withContext(Dispatchers.IO) {
                if (cacheFile.exists() && categorizedImages.isEmpty()) {
                    try {
                        val json = cacheFile.readText()
                        val type = object : TypeToken<Map<String, Map<String, List<MediaItem>>>>() {}.type
                        val cachedBase: Map<String, Map<String, List<MediaItem>>> = Gson().fromJson(json, type)
                        baseCategorizedImages = cachedBase

                        withContext(Dispatchers.Main) {
                            categorizedImages = cachedBase
                            displayedImages = cachedBase // 同步一份到展示列表
                            refreshFlatItemsIfNeeded()
                            isLoading = false
                            hasLoaded = true
                            hasDiskCache = true
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        // 缓存可能损坏，静默跳过
                    }
                }
            }

            // 如果连磁盘缓存都没有（比如第一次安装），且内存里也没有，必须显示 Loading 圈
            if (!hasDiskCache && categorizedImages.isEmpty()) {
                isLoading = true
            }

            // 1.5 极速判定：缓存已加载，且图库元数据与上次完成扫描时一致 -> 直接跳过全量扫描！
            if (hasDiskCache && categorizedImages.isNotEmpty() && scanStateUpToDate(context)) {
                isLoading = false
                hasLoaded = true
                return@launch
            }

            // 2. 缓存缺失 / 元数据有变化 -> 后台静默开启真正的全量扫描（不卡主 UI）
            val categorized = withContext(Dispatchers.Default) {
                classifyImages(context)
            }
            
            // 3. 刷新 UI 并保存新快照
            if (categorized != categorizedImages) {
                categorizedImages = categorized
                displayedImages = categorized // 更新完立刻同步
                refreshFlatItemsIfNeeded()
                
                withContext(Dispatchers.IO) {
                    try {
                        val json = Gson().toJson(baseCategorizedImages ?: categorized)
                        cacheFile.writeText(json)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            persistScanState(context)
            isLoading = false
            hasLoaded = true
        }
    }

    // 🌟 极速判定：把当前图库元数据与上次成功扫描时持久化的状态对比，一致则无需重扫
    private suspend fun scanStateUpToDate(context: Context): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val meta = MediaStoreHelper.fetchImageMetadata(context)
                val ruleCount = AppDatabase.getDatabase(context).ruleDao().getAllRules().size
                val prefs = context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)
                lastScanMetadata = meta
                lastRuleCount = ruleCount
                prefs.getBoolean("scan_completed", false) &&
                    meta.count == prefs.getInt("last_meta_count", -1) &&
                    meta.maxDateAdded == prefs.getLong("last_meta_max_date", -1L) &&
                    meta.videoCount == prefs.getInt("last_meta_video_count", -1) &&
                    meta.videoMaxDateAdded == prefs.getLong("last_meta_video_max_date", -1L) &&
                    ruleCount == prefs.getInt("last_rule_count", -1)
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
    }

    // 🌟 把扫描完成时的图库元数据持久化，供下次冷启动极速判定
    private fun persistScanState(context: Context) {
        val meta = lastScanMetadata ?: return
        try {
            val prefs = context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)
            prefs.edit()
                .putBoolean("scan_completed", true)
                .putInt("last_meta_count", meta.count)
                .putLong("last_meta_max_date", meta.maxDateAdded)
                .putInt("last_meta_video_count", meta.videoCount)
                .putLong("last_meta_video_max_date", meta.videoMaxDateAdded)
                .putInt("last_rule_count", lastRuleCount)
                .apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    // 🌟 核心：直接将指定的图片列表提取并应用新规则
    fun extractSpecificImages(
        context: Context,
        imagesToMove: List<MediaItem>,
        newAlbumName: String,
        onComplete: (Int) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            if (imagesToMove.isEmpty()) {
                withContext(Dispatchers.Main) { onComplete(0) }
                return@launch
            }

            // 获取数据库，为这些图片插入【精准的绝对路径规则】
            val db = AppDatabase.getDatabase(context)
            val ruleDao = db.ruleDao()
            val rules = imagesToMove.map { image ->
                RuleEntity(
                    imagePath = image.path,
                    customAlbumName = newAlbumName
                )
            }
            ruleDao.insertRules(rules)

            // 规则已更新，重置上次扫描规则数强制触发下次完全刷新，并删除缓存
            lastRuleCount = -1
            val cacheFile = File(context.cacheDir, "gallery_snapshot_v4.json")
            if (cacheFile.exists()) {
                cacheFile.delete()
            }

            // 切回主线程，触发 UI 全局刷新并执行成功回调
            withContext(Dispatchers.Main) {
                forceRefreshImages(context) {
                    onComplete(imagesToMove.size)
                }
            }
        }
    }

    // 🌟 核心：仅从指定的当前大相册中提取图片 (保留旧方法防止其他地方用到)
    fun extractImagesFromSpecificAlbum(
        context: Context,
        sourceTopAlbum: String,
        keyword: String,
        newAlbumName: String,
        onComplete: (Int) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val subs = categorizedImages[sourceTopAlbum] ?: return@launch
            
            // 找出这个相册下，所有路径或文件名包含该关键词的图片
            val imagesToMove = subs.values.flatten().filter {
                it.path.contains(keyword, ignoreCase = true) || it.name.contains(keyword, ignoreCase = true)
            }

            if (imagesToMove.isEmpty()) {
                withContext(Dispatchers.Main) { onComplete(0) }
                return@launch
            }

            // 获取数据库，为这些图片插入【精准的绝对路径规则】
            val db = AppDatabase.getDatabase(context)
            val ruleDao = db.ruleDao()
            val rules = imagesToMove.map { image ->
                RuleEntity(
                    imagePath = image.path,
                    customAlbumName = newAlbumName
                )
            }
            ruleDao.insertRules(rules)

            // 规则已更新，重置上次扫描规则数强制触发下次完全刷新，并删除缓存
            lastRuleCount = -1
            val cacheFile = File(context.cacheDir, "gallery_snapshot_v4.json")
            if (cacheFile.exists()) {
                cacheFile.delete()
            }

            // 切回主线程，触发 UI 全局刷新并执行成功回调
            withContext(Dispatchers.Main) {
                forceRefreshImages(context) {
                    onComplete(imagesToMove.size)
                }
            }
        }
    }

    // 手动下拉刷新，强制重新扫描
    fun forceRefreshImages(context: Context, verifyMembership: Boolean = false, onComplete: () -> Unit) {
        viewModelScope.launch {
            val (needsFullScan, newMeta, newRuleCount) = withContext(Dispatchers.IO) {
                val meta = MediaStoreHelper.fetchImageMetadata(context)
                val db = AppDatabase.getDatabase(context)
                val ruleCount = db.ruleDao().getAllRules().size
                
                val changed = lastScanMetadata == null ||
                              lastRuleCount == -1 ||
                              meta.count != lastScanMetadata!!.count || 
                              meta.maxDateAdded != lastScanMetadata!!.maxDateAdded ||
                              meta.videoCount != lastScanMetadata!!.videoCount ||
                              meta.videoMaxDateAdded != lastScanMetadata!!.videoMaxDateAdded ||
                              ruleCount != lastRuleCount
                              
                Triple(changed, meta, ruleCount)
            }
            
            // Moving an existing file can change its album without changing count or DATE_ADDED.
            if (!verifyMembership && !needsFullScan && categorizedImages.isNotEmpty()) {
                // 图库数量、最新日期以及自定义规则都没变，说明没有新图也没有新提取！
                // 直接秒回，避免重新序列化卡顿。
                onComplete()
                return@launch
            }
            
            lastScanMetadata = newMeta
            lastRuleCount = newRuleCount

            val categorized = withContext(Dispatchers.Default) {
                classifyImages(context)
            }
            
            if (categorized != categorizedImages) {
                categorizedImages = categorized
                displayedImages = categorized
                refreshFlatItemsIfNeeded()
                
                withContext(Dispatchers.IO) {
                    try {
                        val cacheFile = File(context.cacheDir, "gallery_snapshot_v4.json")
                        val json = Gson().toJson(baseCategorizedImages ?: categorized)
                        cacheFile.writeText(json)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            persistScanState(context)
            hasLoaded = true
            onComplete()
        }
    }

    // 获取当前正在查看的相册里的所有图片
    fun getCurrentImageList(): List<MediaItem> {
        if (currentSubAlbumName == ALL_SUB_ALBUMS) return getFlattenedImageList()
        return categorizedImages[currentTopAlbumName]?.get(currentSubAlbumName) ?: emptyList()
    }
    
    // 🌟 新增：获取整个大类下所有子相册合并的图片，按照章节数字排序 (实现沉浸式跨文件夹浏览！)
    fun getFlattenedImageList(): List<MediaItem> {
        val subs = categorizedImages[currentTopAlbumName] ?: return emptyList()
        // 自然排序子相册名字，保证章节顺序 (比如 Chapter 1, Chapter 2 能够按顺序播放)
        return subs.entries.sortedBy { entry ->
            val numStr = Regex("\\d+").find(entry.key)?.value ?: "0"
            val num = numStr.toIntOrNull() ?: 0
            String.format("%06d_%s", num, entry.key)
        }.flatMap { it.value }
    }

    // 重新加载并分类数据，用于用户新增或删除了相册规则后刷新
    fun reloadRulesAndReclassify(context: Context) {
        hasLoaded = false
        loadImagesIfNeeded(context)
    }

    // 🌟 用于设置持久化的 SharedPreferences 引用 (loadSettings 时初始化)
    private var contextPrefs: android.content.SharedPreferences? = null

    // 初始化时加载保存的壁纸
    fun loadWallpaper(context: Context) {
        val prefs = context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)
        customWallpaperUri = prefs.getString("custom_wallpaper", null)
    }

    // 🌟 初始化时加载所有设置项 (壁纸 + 动图预览 + 视频预览模式 + 智能增强开关)
    fun loadSettings(context: Context) {
        val prefs = context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)
        contextPrefs = prefs
        customWallpaperUri = prefs.getString("custom_wallpaper", null)
        hubDisplayName = prefs.getString("hub_display_name", "User").orEmpty().ifBlank { "User" }
        hubAvatarUri = prefs.getString("hub_avatar_uri", null)
        hubSurfaceOpacity = prefs.getFloat("hub_surface_opacity", 0.82f).coerceIn(0f, 1f)
        hubBottomBarOpacity = prefs.getFloat("hub_bottom_bar_opacity", 0.86f).coerceIn(0f, 1f)
        hubEdgeFadeStrength = prefs.getFloat("hub_edge_fade_strength", 0.75f).coerceIn(0f, 1f)
        excludedDiscoveryAlbums = DiscoveryMode.entries.associateWith { mode ->
            prefs.getStringSet(mode.preferenceKey, emptySet()).orEmpty().toSet()
        }
        favoriteMediaUris = prefs.getStringSet("favorite_media_uris", emptySet()).orEmpty().toSet()
        gifPreviewEnabled = prefs.getBoolean("gif_preview", false)
        videoPreviewMode = loadVideoPreviewMode(prefs)
        albumSlideshowEnabled = prefs.getBoolean("album_slideshow", false)
        albumSlideshowDelaySec = prefs.getInt("album_slideshow_delay", 20).coerceIn(5, 60)
        albumSlideshowIntervalSec = prefs.getInt("album_slideshow_interval", 5).coerceIn(3, 30)
        albumSlideshowBlurPx = prefs.getInt("album_slideshow_blur", 40).coerceIn(0, 80)
        pagerBlurEnabled = prefs.getBoolean("pager_blur", true)
        customCoverEnabled = prefs.getBoolean("custom_cover_enabled", false)
        coverBlurRadiusPx = prefs.getInt("cover_blur", 20).coerceIn(0, 80)
        gridColumns = prefs.getInt("grid_columns", 3).coerceIn(2, 5)
        gridSpacingDp = prefs.getInt("grid_spacing", 8).coerceIn(4, 24)
        fileTreeMode = prefs.getBoolean("file_tree", false)
        loadCustomCovers(prefs)
        loadPhotoTagOverrides(context)
    }

    private fun loadPhotoTagOverrides(context: Context) {
        if (photoTagOverridesLoaded) return
        photoTagOverridesLoaded = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            val dao = withContext(Dispatchers.IO) { AppDatabase.getDatabase(appContext).photoTagDao() }
            val saved = withContext(Dispatchers.Default) {
                dao.getAll().groupBy { it.mediaPath }
                    .mapValues { (_, values) -> values.associate { it.tag to it.enabled } }
            }
            // A quick edit made before the initial query finished takes priority.
            photoTagOverrides = if (photoTagOverrides.isEmpty()) saved else saved.toMutableMap().apply {
                photoTagOverrides.forEach { (path, edits) -> put(path, saved[path].orEmpty() + edits) }
            }
            dao.recentAdditions().collect { recentPhotoTags = it }
        }
    }

    fun tagsFor(item: MediaItem): Set<String> =
        if (item.mediaType == MediaType.VIDEO) emptySet()
        else PhotoTagIndex.tagsFor(item.name, photoTagOverrides[item.path].orEmpty(), wdPhotoTags[item.id].orEmpty())

    fun suggestedPhotoTags(item: MediaItem): List<String> {
        val assigned = tagsFor(item)
        val personal = personalPhotoTags(item)
        return (personal + popularPhotoTags).distinct().filter { it !in assigned }
    }

    fun personalPhotoTags(item: MediaItem): List<String> {
        val assigned = tagsFor(item)
        return photoTagOverrides.values.asSequence()
            .flatMap { it.asSequence() }
            .filter { it.value }
            .map { it.key }
            .groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.map { it.key }
            .filter { it !in assigned }
    }

    fun setPhotoTag(context: Context, item: MediaItem, rawTag: String, enabled: Boolean): Boolean {
        if (item.mediaType == MediaType.VIDEO) return false
        val tag = PhotoTagIndex.normalize(rawTag) ?: return false
        val automatic = tag in FilenameTagParser.extract(item.name) || tag in wdPhotoTags[item.id].orEmpty()
        val previous = photoTagOverrides[item.path].orEmpty()
        val updated = previous.toMutableMap().apply {
            if (enabled == automatic) remove(tag) else put(tag, enabled)
        }
        photoTagOverrides = photoTagOverrides + (item.path to updated)
        viewModelScope.launch {
            photoTagWriteMutex.withLock {
                withContext(Dispatchers.IO) {
                    val dao = AppDatabase.getDatabase(context).photoTagDao()
                    if (enabled == automatic) dao.delete(item.path, tag)
                    else dao.upsert(PhotoTagOverride(item.path, tag, enabled))
                }
            }
        }
        return true
    }

    // 🌟 读取视频预览模式，兼容旧的布尔开关 key (video_preview)
    private fun loadVideoPreviewMode(prefs: android.content.SharedPreferences): VideoPreviewMode {
        prefs.getString("video_preview_mode", null)?.let { stored ->
            VideoPreviewMode.entries.firstOrNull { it.name == stored }?.let { return it }
        }
        // 旧版本存的是布尔开关：true -> MIXED (真播放 + 抽帧兜底，对老用户最友好)，false -> OFF
        if (prefs.contains("video_preview")) {
            val legacy = prefs.getBoolean("video_preview", false)
            prefs.edit().remove("video_preview").putString("video_preview_mode", if (legacy) VideoPreviewMode.MIXED.name else VideoPreviewMode.OFF.name).apply()
            return if (legacy) VideoPreviewMode.MIXED else VideoPreviewMode.OFF
        }
        return VideoPreviewMode.OFF
    }

    // 设置并保存自定义壁纸
    fun setCustomWallpaper(context: Context, uriString: String?) {
        val prefs = context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("custom_wallpaper", uriString).apply()
        customWallpaperUri = uriString
    }

    fun updateHubDisplayName(name: String) {
        hubDisplayName = name.take(24)
        contextPrefs?.edit()?.putString("hub_display_name", hubDisplayName)?.apply()
    }

    fun updateHubAvatar(uri: String?) {
        hubAvatarUri = uri
        contextPrefs?.edit()?.putString("hub_avatar_uri", uri)?.apply()
    }

    fun updateHubSurfaceOpacity(value: Float) {
        hubSurfaceOpacity = value.coerceIn(0f, 1f)
        contextPrefs?.edit()?.putFloat("hub_surface_opacity", hubSurfaceOpacity)?.apply()
    }

    fun updateHubBottomBarOpacity(value: Float) {
        hubBottomBarOpacity = value.coerceIn(0f, 1f)
        contextPrefs?.edit()?.putFloat("hub_bottom_bar_opacity", hubBottomBarOpacity)?.apply()
    }

    fun updateHubEdgeFadeStrength(value: Float) {
        hubEdgeFadeStrength = value.coerceIn(0f, 1f)
        contextPrefs?.edit()?.putFloat("hub_edge_fade_strength", hubEdgeFadeStrength)?.apply()
    }

    fun isDiscoveryAlbumIncluded(mode: DiscoveryMode, albumName: String): Boolean =
        albumName !in excludedDiscoveryAlbums[mode].orEmpty()

    fun setDiscoveryAlbumIncluded(mode: DiscoveryMode, albumName: String, included: Boolean) {
        val excluded = excludedDiscoveryAlbums[mode].orEmpty()
        val updated = if (included) excluded - albumName else excluded + albumName
        excludedDiscoveryAlbums = excludedDiscoveryAlbums + (mode to updated)
        contextPrefs?.edit()?.putStringSet(mode.preferenceKey, updated.toSet())?.apply()
    }

    fun setAllDiscoveryAlbumsIncluded(mode: DiscoveryMode, albumNames: Collection<String>, included: Boolean) {
        val excluded = excludedDiscoveryAlbums[mode].orEmpty()
        val updated = if (included) excluded - albumNames.toSet() else excluded + albumNames
        excludedDiscoveryAlbums = excludedDiscoveryAlbums + (mode to updated)
        contextPrefs?.edit()?.putStringSet(mode.preferenceKey, updated.toSet())?.apply()
    }

    fun toggleFavorite(item: MediaItem) {
        val uri = item.contentUri.toString()
        favoriteMediaUris = if (uri in favoriteMediaUris) favoriteMediaUris - uri else favoriteMediaUris + uri
        contextPrefs?.edit()?.putStringSet("favorite_media_uris", favoriteMediaUris.toSet())?.apply()
    }

    // 🌟 设置：开关动图预览
    fun updateGifPreviewEnabled(enabled: Boolean) {
        gifPreviewEnabled = enabled
        contextPrefs?.edit()?.putBoolean("gif_preview", enabled)?.apply()
    }

    // 🌟 设置：更新视频预览模式
    fun updateVideoPreviewMode(mode: VideoPreviewMode) {
        videoPreviewMode = mode
        contextPrefs?.edit()?.putString("video_preview_mode", mode.name)?.apply()
    }

    // 🌟 设置：开关相册幻灯片
    fun updateAlbumSlideshowEnabled(enabled: Boolean) {
        albumSlideshowEnabled = enabled
        contextPrefs?.edit()?.putBoolean("album_slideshow", enabled)?.apply()
    }

    // 🌟 设置：相册幻灯片闲置触发时长 (秒)
    fun updateAlbumSlideshowDelay(sec: Int) {
        albumSlideshowDelaySec = sec.coerceIn(5, 60)
        contextPrefs?.edit()?.putInt("album_slideshow_delay", albumSlideshowDelaySec)?.apply()
    }

    // 🌟 设置：相册幻灯片单图停顿时长 (秒)
    fun updateAlbumSlideshowInterval(sec: Int) {
        albumSlideshowIntervalSec = sec.coerceIn(3, 30)
        contextPrefs?.edit()?.putInt("album_slideshow_interval", albumSlideshowIntervalSec)?.apply()
    }

    // 🌟 设置：相册幻灯片背景模糊度 (px)
    fun updateAlbumSlideshowBlur(px: Int) {
        albumSlideshowBlurPx = px.coerceIn(0, 80)
        contextPrefs?.edit()?.putInt("album_slideshow_blur", albumSlideshowBlurPx)?.apply()
    }

    // 🌟 设置：开关全屏查看图片的模糊背景
    fun updatePagerBlurEnabled(enabled: Boolean) {
        pagerBlurEnabled = enabled
        contextPrefs?.edit()?.putBoolean("pager_blur", enabled)?.apply()
    }

    // 🌟 设置：开关相册封面自定义
    fun updateCustomCoverEnabled(enabled: Boolean) {
        customCoverEnabled = enabled
        contextPrefs?.edit()?.putBoolean("custom_cover_enabled", enabled)?.apply()
    }

    // 🌟 设置：封面磨砂模糊度 (px)
    fun updateCoverBlurRadius(px: Int) {
        coverBlurRadiusPx = px.coerceIn(0, 80)
        contextPrefs?.edit()?.putInt("cover_blur", coverBlurRadiusPx)?.apply()
    }

    // 🌟 设置：首页网格列数 (2~5)
    fun updateGridColumns(cols: Int) {
        gridColumns = cols.coerceIn(2, 5)
        contextPrefs?.edit()?.putInt("grid_columns", gridColumns)?.apply()
    }

    // 🌟 设置：首页网格间距 (dp)
    fun updateGridSpacing(spacingDp: Int) {
        gridSpacingDp = spacingDp.coerceIn(4, 24)
        contextPrefs?.edit()?.putInt("grid_spacing", gridSpacingDp)?.apply()
    }

    // 🌟 设置：首页文件树查看模式
    fun updateFileTreeMode(enabled: Boolean) {
        fileTreeMode = enabled
        contextPrefs?.edit()?.putBoolean("file_tree", enabled)?.apply()
    }

    // 🌟 设置：为相册设置自定义封面 (相册Key -> 封面图片 contentUri)
    fun setAlbumCover(albumKey: String, mediaUri: String) {
        customCovers = customCovers + (albumKey to mediaUri)
        persistCustomCovers()
    }

    // 🌟 设置：清除相册的自定义封面，恢复默认 (第一张)
    fun clearAlbumCover(albumKey: String) {
        customCovers = customCovers - albumKey
        persistCustomCovers()
    }

    // 🌟 解析相册的自定义封面 (返回 null 表示无自定义封面或已关闭该功能)
    fun resolveAlbumCover(subAlbums: Map<String, List<MediaItem>>, albumKey: String): MediaItem? {
        if (!customCoverEnabled) return null
        val uri = customCovers[albumKey] ?: return null
        for ((_, imgs) in subAlbums) {
            imgs.firstOrNull { it.contentUri.toString() == uri }?.let { return it }
        }
        return null
    }

    private fun loadCustomCovers(prefs: android.content.SharedPreferences) {
        val json = prefs.getString("custom_covers", null) ?: return
        try {
            val type = object : TypeToken<Map<String, String>>() {}.type
            customCovers = Gson().fromJson(json, type) ?: emptyMap()
        } catch (e: Exception) {
            customCovers = emptyMap()
        }
    }

    private fun persistCustomCovers() {
        try {
            contextPrefs?.edit()?.putString("custom_covers", Gson().toJson(customCovers))?.apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

// 🌟 Phase 2: 将分类结果中的 GIF 统一抽离到 "GIF 动图" 顶层相册 (不改动 SmartClassifier 的分类启发式)
//    Phase 2.5: GIF 相册内部保留原分类完整两层级 (来源 / 作品)，并额外保留 "全部" 汇总
private fun applyGifAlbum(
    map: Map<String, Map<String, List<MediaItem>>>
): Map<String, Map<String, List<MediaItem>>> {
    if (map.isEmpty()) return map

    val gifs = mutableListOf<MediaItem>()
    val gifGroups = mutableMapOf<String, MutableList<MediaItem>>()
    val result = mutableMapOf<String, MutableMap<String, MutableList<MediaItem>>>()

    for ((top, subs) in map) {
        for ((sub, imgs) in subs) {
            val (gifImgs, staticImgs) = imgs.partition { it.mediaType == MediaType.GIF }
            if (gifImgs.isNotEmpty()) {
                gifs.addAll(gifImgs)
                val gifGroupName = if (sub == "全部") top else "$top / $sub"
                gifGroups.getOrPut(gifGroupName) { mutableListOf() }.addAll(gifImgs)
            }
            if (staticImgs.isNotEmpty()) {
                result.getOrPut(top) { mutableMapOf() }
                    .getOrPut(sub) { mutableListOf() }
                    .addAll(staticImgs)
            }
        }
    }

    if (gifs.isNotEmpty()) {
        val gifAlbum = mutableMapOf<String, MutableList<MediaItem>>()
        gifGroups.forEach { (groupName, imgs) ->
            gifAlbum[groupName] = imgs.sortedByDescending { it.dateAdded }.toMutableList()
        }
        result["GIF 动图"] = gifAlbum
    }
    return result
}

internal suspend fun loadAlbumIndex(context: Context, strict: Boolean = false): Map<String, Map<String, List<MediaItem>>> {
    val images = MediaStoreHelper.fetchAllImages(context, strict)
    val videos = try {
        MediaStoreHelper.fetchAllVideos(context, strict)
    } catch (_: SecurityException) {
        // Android 13+ can grant image access independently from videos.
        emptyList()
    }
    val db = AppDatabase.getDatabase(context)
    val customRulesMap = db.ruleDao().getAllRules().associate { it.imagePath to it.customAlbumName }
    return applyGifAlbum(SmartClassifier.classify(images + videos, customRulesMap))
}
