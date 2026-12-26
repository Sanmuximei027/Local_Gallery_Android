package com.example.localgallery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

internal val TrialInk = Color(0xFF251F25)
internal val TrialAccent = Color(0xFFE03643)
private const val TrialCandidateLimit = 300
private const val TrialSeedLimit = 5

@Composable
fun HeartTrialScreen(
    eligiblePhotos: List<MediaItem>,
    favoriteUris: Set<String>,
    cachedResult: HeartTrialResult?,
    onResult: (HeartTrialResult?) -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    onBack: () -> Unit
) {
    var comparison by rememberSaveable { mutableStateOf(false) }
    if (ComparisonEntry.isNotEmpty() && comparison) {
        HeartComparison(eligiblePhotos, favoriteUris, onToggleFavorite, onOpenMedia) { comparison = false }
        return
    }
    val context = LocalContext.current
    var batch by rememberSaveable { mutableIntStateOf(0) }
    var requested by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val favoritesAtEntry = remember(batch, eligiblePhotos) {
        eligiblePhotos.filter { it.contentUri.toString() in favoriteUris }
    }
    val availableCount = eligiblePhotos.size - favoritesAtEntry.size

    LaunchedEffect(batch, eligiblePhotos) {
        if (cachedResult != null) return@LaunchedEffect
        if (!requested) return@LaunchedEffect
        progress = 0
        error = false
        if (favoritesAtEntry.isEmpty() || availableCount == 0) {
            running = false
            return@LaunchedEffect
        }
        val random = Random(System.nanoTime())
        val seeds = favoritesAtEntry.shuffled(random).take(TrialSeedLimit)
        val selectedSeedUris = favoritesAtEntry.mapTo(HashSet()) { it.contentUri.toString() }
        val candidates = eligiblePhotos.asSequence()
            .filter { it.contentUri.toString() !in selectedSeedUris }
            .toList().shuffled(random).take(TrialCandidateLimit)
        total = candidates.size
        running = true
        try {
            onResult(runHeartTrial(context, seeds, candidates) { done, _ ->
                withContext(Dispatchers.Main.immediate) { progress = done }
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = true
        } finally {
            running = false
        }
    }

    HeartTrialGrid {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                    Text("心动模式 · 试验推荐", fontWeight = FontWeight.Bold, color = TrialInk)
                    Spacer(Modifier.weight(1f))
                    if (!running && cachedResult != null) {
                        TextButton(onClick = { onResult(null); batch++ }) { Text("换一批", color = TrialAccent) }
                    }
                }
                if (ComparisonEntry.isNotEmpty() && !running) {
                    TextButton(onClick = { comparison = true }) { Text(ComparisonEntry, color = TrialAccent) }
                }
                Text(
                    "从已点红心的图片出发，在本次最多 $TrialCandidateLimit 张未收藏照片中寻找画面相近的图片。结果只代表这次抽样，还不能判断画风。",
                    color = TrialInk.copy(alpha = 0.72f)
                )
                when {
                    favoritesAtEntry.isEmpty() -> Text("当前允许的来源相册里还没有红心。先在看图时点几张喜欢的照片。")
                    availableCount == 0 -> Text("允许的来源相册里没有可推荐的未收藏照片。")
                    !requested && cachedResult == null -> {
                        Text("上一轮试用反馈：处理偏慢，内容和画风都不像。图像模型试验改为手动开始，不会每次进入都重新处理。")
                        Button(onClick = { requested = true; batch++ }) { Text("再次试验 300 张") }
                    }
                    running -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = TrialAccent)
                        Text("正在本机比较图片：$progress / $total。返回即可停止。")
                    }
                    error -> {
                        Text("这次试验没有完成，原图和红心未受影响。")
                        Button(onClick = { onResult(null); batch++ }) { Text("重试") }
                    }
                    cachedResult != null -> {
                        val ready = cachedResult
                        Text("使用 ${ready.seedsUsed} 张红心，对比 ${ready.scanned} 张候选，展示 ${ready.matches.size} 张。跳过 ${ready.failed} 张无法读取的图片。")
                        if (ready.matches.isEmpty()) Text("暂时没有可展示的结果，可以换一批再试。")
                    }
                }
            }
        }
        val matches = cachedResult?.matches.orEmpty()
        itemsIndexed(matches, key = { _, match -> match.item.contentUri.toString() }) { index, match ->
            HeartTrialPhoto(
                item = match.item,
                seed = match.seed,
                liked = match.item.contentUri.toString() in favoriteUris,
                onToggleFavorite = onToggleFavorite,
                onOpen = { onOpenMedia(matches.map { it.item }, index) }
            )
        }
    }
}

@Composable
internal fun HeartTrialGrid(content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        content = content
    )
}

@Composable
internal fun HeartTrialPhoto(
    item: MediaItem,
    seed: MediaItem? = null,
    liked: Boolean,
    onToggleFavorite: (MediaItem) -> Unit,
    onOpen: () -> Unit
) {
    Box(
        Modifier.fillMaxWidth().height(210.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFE8DFD6))
            .clickable(onClick = onOpen)
    ) {
        GridImageThumb(
            mediaItem = item,
            contentDescription = "相似推荐照片",
            modifier = Modifier.fillMaxSize()
        )
        if (seed != null) Row(
            modifier = Modifier.align(Alignment.BottomStart)
                .padding(7.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.68f))
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            GridImageThumb(
                mediaItem = seed,
                contentDescription = "参考的红心照片",
                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(5.dp))
            )
            Text("相似于红心", color = Color.White, fontSize = 11.sp)
        }
        IconButton(
            onClick = { onToggleFavorite(item) },
            modifier = Modifier.align(Alignment.TopEnd)
                .padding(6.dp)
                .size(38.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.58f))
        ) {
            Icon(
                if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (liked) "取消红心" else "加入红心",
                tint = if (liked) TrialAccent else Color.White
            )
        }
    }
}
