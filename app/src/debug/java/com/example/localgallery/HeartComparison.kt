package com.example.localgallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel

internal const val ComparisonEntry = "DINOv2 对比试验"

@Composable
internal fun HeartComparison(
    eligiblePhotos: List<MediaItem>,
    favoriteUris: Set<String>,
    onToggleFavorite: (MediaItem) -> Unit,
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    onBack: () -> Unit
) {
    val state = viewModel<WdTrialState>()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val favorites by rememberUpdatedState(favoriteUris)
    DisposableEffect(lifecycle, eligiblePhotos) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> state.update(eligiblePhotos, favorites)
                Lifecycle.Event.ON_PAUSE -> state.leave()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            state.leave()
        }
    }
    BackHandler(onBack = onBack)

    val results = state.results
    val progress = state.progress
    val ready = results?.takeIf { state.completedLimit > 0 }
    val seeds = ready?.run { sample.seeds.filter { it in favoriteUris && common(it) } }.orEmpty()
    val selected = state.selection?.takeIf { it in seeds } ?: seeds.firstOrNull()
    val candidates = ready?.run { sample.candidates.filter { it !in favoriteUris && common(it) } }.orEmpty()
    val model = state.model
    val mode = state.dinoMode
    val ranked = remember(ready, selected, candidates, model, mode) {
        if (selected == null || ready == null) emptyList() else ready.ranked(selected, candidates, model, mode)
    }
    val photos = ready?.let { ranked.map(it.items::getValue) }.orEmpty()
    val canExpand = ready != null && state.completedLimit == 30 &&
        ready.sample.candidates.any { it !in favoriteUris && it !in ready.dino }
    fun start(limit: Int) = state.update(eligiblePhotos, favoriteUris, limit)

    HeartTrialGrid {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回心动模式")
                    }
                    Text(ComparisonEntry, fontWeight = FontWeight.Bold, color = TrialInk)
                }
                state.problem?.let { Text(it, color = TrialAccent) }
                if (progress != null) {
                    if (progress.total > 0) {
                        LinearProgressIndicator(
                            progress = { progress.done.toFloat() / progress.total },
                            modifier = Modifier.fillMaxWidth(), color = TrialAccent
                        )
                    } else LinearProgressIndicator(Modifier.fillMaxWidth(), color = TrialAccent)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (progress.total == 0) progress.stage
                            else "${progress.stage} · ${progress.done} / ${progress.total} 次提取", color = TrialInk)
                        TextButton(onClick = state::cancel) { Text("取消", color = TrialAccent) }
                    }
                } else if (ready == null) {
                    Text("从允许的来源中固定抽取最多 10 张红心和 300 张未收藏静态图。先用 DINOv2 和原模型对比前 30 张候选，可另加较慢的 WD 查看标签。结果仅在本机临时使用。", color = TrialInk)
                    Button(onClick = { start(30) }) {
                        Text(if (results == null) "开始对比" else "继续对比")
                    }
                } else {
                    Text("共同成功 · ${seeds.size} 张红心，${candidates.size} 张候选", color = TrialInk)
                    val wdFailures = if (ready.includeWd) "，WD ${ready.wd.values.count { it == null }} 张" else ""
                    Text("失败 · DINOv2 ${ready.dino.values.count { it == null }} 张，原模型 ${ready.mobile.values.count { it == null }} 张$wdFailures",
                        color = TrialInk, fontSize = 13.sp)
                    state.report?.let { Performance(it, state.wdReport) }
                    if (canExpand && seeds.isNotEmpty()) {
                        TextButton(onClick = { start(300) }) {
                            Text("扩至 ${ready.sample.candidates.count { it !in favoriteUris }} 张候选（WD 另选）", color = TrialAccent)
                        }
                    }
                    if (selected == null || candidates.isEmpty()) {
                        Text(if (selected == null) "本批没有共同可用的红心。" else "本批没有共同可用的未收藏候选。")
                        if (selected == null || !canExpand) {
                            Text("请检查来源和红心是否仍可用。已失败的图片在本次会话内不会重复处理。", fontSize = 13.sp)
                            TextButton(onClick = { state.restart(eligiblePhotos, favoriteUris) }) { Text("按当前来源重新取样") }
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(seeds, key = { it }) { id ->
                                val shape = RoundedCornerShape(10.dp)
                                GridImageThumb(
                                    ready.items.getValue(id), "选择参考红心",
                                    Modifier.size(66.dp)
                                        .then(if (id == selected) Modifier.border(3.dp, TrialAccent, shape) else Modifier)
                                        .padding(4.dp).clip(shape)
                                        .clickable { state.selection = id }
                                )
                            }
                        }
                        if (ready.includeWd) Text(suggestions(ready.wd[selected]), color = TrialInk)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(model == TrialModel.DINO, { state.model = TrialModel.DINO }, { Text("DINOv2") })
                            FilterChip(model == TrialModel.MOBILE, { state.model = TrialModel.MOBILE }, { Text("原模型") })
                            if (ready.includeWd) {
                                FilterChip(model == TrialModel.WD, { state.model = TrialModel.WD }, { Text("WD") })
                            } else {
                                TextButton(onClick = {
                                    state.update(eligiblePhotos, favoriteUris, state.completedLimit, addWd = true)
                                }) { Text("加入 WD", color = TrialAccent) }
                            }
                        }
                        if (model == TrialModel.DINO) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(mode == DinoMode.COMBINED, { state.dinoMode = DinoMode.COMBINED }, { Text("综合") })
                                FilterChip(mode == DinoMode.CONTENT, { state.dinoMode = DinoMode.CONTENT }, { Text("内容") })
                                FilterChip(mode == DinoMode.STYLE, { state.dinoMode = DinoMode.STYLE }, { Text("画风") })
                            }
                        }
                        Text("按所选红心的余弦相似度排序 · 前 ${ranked.size} 张", color = TrialInk, fontSize = 13.sp)
                    }
                }
            }
        }
        if (ready != null && progress == null) {
            itemsIndexed(ranked, key = { _, id -> id }) { index, id ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HeartTrialPhoto(
                        item = photos[index], liked = id in favoriteUris, onToggleFavorite = onToggleFavorite,
                        onOpen = { onOpenMedia(photos, index) }
                    )
                    if (ready.includeWd) {
                        Text(suggestions(ready.wd[id]), color = TrialInk, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}

private fun suggestions(feature: WdFeature?) =
    "AI 建议 · " + feature?.tags.orEmpty().joinToString(" · ").ifEmpty { "暂无" }

@Composable
private fun Performance(report: WdReport, wdReport: WdReport?) {
    fun timing(name: String, t: WdTiming) = if (t.success + t.failed == 0) "$name 复用已有结果"
        else "$name 加载 ${t.loadMs} ms，单图中位 ${t.medianMs} ms，处理 ${t.batchMs / 1000.0} 秒"
    val peak = (wdReport?.peakRssKiB ?: report.peakRssKiB)?.let { "，进程历史峰值 ${it / 1024} MiB" }.orEmpty()
    val elapsedMs = report.elapsedMs + (wdReport?.elapsedMs ?: 0L)
    Text(
        "本轮 ${elapsedMs / 1000.0} 秒$peak\n" +
            timing("DINOv2", report.dino) + "\n" + timing("原模型", report.mobile) +
            wdReport?.let { "\n" + timing("WD", it.wd) }.orEmpty(),
        color = TrialInk.copy(alpha = 0.72f), fontSize = 12.sp, lineHeight = 16.sp
    )
}
