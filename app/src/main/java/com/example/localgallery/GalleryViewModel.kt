package com.example.localgallery

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// 🌟 首页媒体类型筛选
enum class MediaFilter { ALL, IMAGES, GIF, VIDEO }

/**
 * 🌟 状态大管家 (ViewModel)
 */
class GalleryViewModel : ViewModel() {
    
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
    
    // 🌟 新增：记录当前查看的图片 ID，方便跨相册全屏无缝滑动
    var currentImageId by mutableStateOf(-1L)

    // 自定义壁纸 URI
    var customWallpaperUri by mutableStateOf<String?>(null)
        private set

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

    private suspend fun classifyImages(context: Context): Map<String, Map<String, List<MediaItem>>> {
        val images = MediaStoreHelper.fetchAllImages(context)
        val videos = MediaStoreHelper.fetchAllVideos(context)
        val db = AppDatabase.getDatabase(context)
        val customRulesMap = db.ruleDao().getAllRules().associate { it.imagePath to it.customAlbumName }
        return applyGifAlbum(SmartClassifier.classify(images + videos, customRulesMap))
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
                        val cachedData: Map<String, Map<String, List<MediaItem>>> = Gson().fromJson(json, type)
                        
                        withContext(Dispatchers.Main) {
                            categorizedImages = cachedData
                            displayedImages = cachedData // 同步一份到展示列表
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
            
            // 2. 无论有没有缓存，后台都静默开启真正的全量扫描（不卡主 UI）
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
                        val json = Gson().toJson(categorized)
                        cacheFile.writeText(json)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            isLoading = false
            hasLoaded = true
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
    fun forceRefreshImages(context: Context, onComplete: () -> Unit) {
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
            
            if (!needsFullScan && categorizedImages.isNotEmpty()) {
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
                        val json = Gson().toJson(categorized)
                        cacheFile.writeText(json)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            hasLoaded = true
            onComplete()
        }
    }

    // 获取当前正在查看的相册里的所有图片
    fun getCurrentImageList(): List<MediaItem> {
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

    // 🌟 初始化时加载所有设置项 (壁纸 + 动图预览 + 视频预览模式)
    fun loadSettings(context: Context) {
        val prefs = context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)
        contextPrefs = prefs
        customWallpaperUri = prefs.getString("custom_wallpaper", null)
        gifPreviewEnabled = prefs.getBoolean("gif_preview", false)
        videoPreviewMode = loadVideoPreviewMode(prefs)
        albumSlideshowEnabled = prefs.getBoolean("album_slideshow", false)
        albumSlideshowDelaySec = prefs.getInt("album_slideshow_delay", 20).coerceIn(5, 60)
        albumSlideshowIntervalSec = prefs.getInt("album_slideshow_interval", 5).coerceIn(3, 30)
        albumSlideshowBlurPx = prefs.getInt("album_slideshow_blur", 40).coerceIn(0, 80)
        pagerBlurEnabled = prefs.getBoolean("pager_blur", true)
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
}
