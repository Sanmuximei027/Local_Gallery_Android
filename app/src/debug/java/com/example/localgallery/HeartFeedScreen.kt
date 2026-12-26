package com.example.localgallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun HeartFeedScreen(
    feed: HeartFeed,
    albums: Map<String, Int>,
    selected: Set<String>,
    model: TrialModel,
    onSelect: (Set<String>) -> Unit,
    onModel: (TrialModel) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onLegacy: () -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onOpenMedia: (List<MediaItem>, Int) -> Unit,
    onBack: () -> Unit,
    notifications: Boolean = true,
    importing: Boolean = false,
    tagMessage: String? = null,
    onImportTags: (() -> Unit)? = null
) {
    val busy = feed.running || feed.checking || importing
    val sources = remember(selected, albums) { selected.filter { it in albums }.sorted() }
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        HeartAlbumPicker(albums, sources, onDismiss = { picking = false }) {
            picking = false
            if (!busy) onSelect(it)
        }
    }
    // Wait for saved album choices before consuming a batch restored from the viewer.
    val shown = if (selected.isEmpty()) null else rememberSaveable(model, selected) {
        mutableStateOf(longArrayOf())
    }
    val recommendations = HeartRecommendations.forModel(model)
    val page = remember(feed.photos, shown?.value, model) {
        if (shown == null) emptyList() else recommendations.draw(feed.photos, shown.value)
    }
    LaunchedEffect(page, shown) {
        if (shown != null && page.isNotEmpty()) {
            recommendations.record(page)
            val ids = LongArray(page.size) { page[it].id }
            if (!shown.value.contentEquals(ids)) shown.value = ids
        }
    }
    val links = ButtonDefaults.textButtonColors(contentColor = TrialAccent)
    HeartTrialGrid {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                    Text("心动模式", Modifier.weight(1f), color = TrialInk, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onLegacy, enabled = !busy, colors = links) { Text("旧版试验") }
                }
                Text("参考所有可读取的红心静态图，只推荐本页所选相册里未收藏的图片。", color = TrialInk)
                Text(if (notifications) "手动开始后，锁屏或切到后台仍可扫描。可在通知栏暂停和继续。"
                    else "请允许 PicHub 发送通知以查看后台进度。通知关闭时仍可在此页暂停和继续。",
                    color = TrialInk.copy(alpha = .74f),
                    fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val scope = if (sources.isEmpty()) "尚未选择推荐来源"
                        else "${sources.size} 个相册 · ${sources.joinToString("、")}"
                    Text(scope, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        fontSize = 14.sp, color = TrialInk)
                    TextButton(onClick = { picking = true }, enabled = !busy, colors = links) { Text("选择相册") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(model == TrialModel.WD, { onModel(TrialModel.WD) }, { Text("WD") }, enabled = !busy)
                    FilterChip(model == TrialModel.DINO, { onModel(TrialModel.DINO) }, { Text("DINOv2") }, enabled = !busy)
                }
                HeartFeedProgress(feed, model, sources.isNotEmpty(), onStart, onPause, importing, onImportTags)
                if (tagMessage != null) Text(tagMessage, color = TrialInk, fontSize = 13.sp)
                if (page.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("为你推荐 · 本批 ${page.size} 张", Modifier.weight(1f),
                            color = TrialInk, fontWeight = FontWeight.Bold)
                        if (page.size > 1) {
                            TextButton(onClick = { shown?.value = longArrayOf() }, colors = links) {
                                Text(if (feed.photos.size > HeartPageSize) "换一批" else "打乱顺序")
                            }
                        }
                    }
                }
            }
        }
        itemsIndexed(page, key = { _, item -> item.id }) { index, item ->
            HeartTrialPhoto(item, liked = false, onToggleFavorite = onToggleFavorite,
                onOpen = { onOpenMedia(page, index) })
        }
    }
}

@Composable
private fun HeartFeedProgress(
    feed: HeartFeed, model: TrialModel, hasSources: Boolean, onStart: () -> Unit, onPause: () -> Unit,
    importing: Boolean, onImportTags: (() -> Unit)?
) {
    val total = feed.hearts + feed.candidates
    val cached = feed.readyHearts + feed.readyCandidates
    val wd = if (model == TrialModel.WD) cached else feed.otherCached
    val done = if (feed.running) cached + feed.failed else cached
    val checking = feed.checking || feed.running && total == 0
    val partial = feed.paused || done in 1 until total
    val hint = when {
        feed.running || feed.checking -> feed.stage
        !hasSources -> "请先选择相册，切换模型不会自动扫描。"
        feed.hearts == 0 -> "还没有可用的红心，请先收藏几张静态图。"
        feed.candidates == 0 -> "所选相册里没有未收藏的静态图。"
        feed.paused -> "已暂停，继续时会复用本机缓存。"
        partial -> "继续扫描时会复用本机缓存。"
        done > 0 -> "更新时只分析新增、修改或之前失败的图片。"
        else -> "WD 和 DINOv2 分别计算，切换模型不会自动扫描。"
    }
    if (!checking && hasSources && feed.hearts > 0 && feed.candidates > 0) {
        val dino = if (model == TrialModel.DINO) cached else feed.otherCached
        Text("本批缓存  WD $wd / $total    DINOv2 $dino / $total", color = TrialInk, fontSize = 13.sp)
        Text("红心 ${feed.readyHearts} / ${feed.hearts}    候选 ${feed.readyCandidates} / ${feed.candidates}",
            color = TrialInk, fontSize = 14.sp)
    }
    if (checking) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = TrialAccent)
    } else if (feed.running || partial) {
        LinearProgressIndicator(progress = { done.toFloat() / total.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth(), color = TrialAccent)
    }
    if (hint.isNotEmpty()) Text(hint, color = TrialInk.copy(alpha = .74f), fontSize = 13.sp)
    if (!checking && (feed.reused > 0 || feed.failed > 0)) {
        val skipped = if (feed.failed > 0) " · 本次跳过 ${feed.failed} 张" else ""
        Text("复用缓存 ${feed.reused} 张$skipped", color = TrialInk, fontSize = 13.sp)
    }
    feed.error?.let { Text(it, color = TrialAccent, fontSize = 14.sp) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (feed.running) {
            Button(onClick = onPause) { Text("暂停扫描") }
            feed.estimateSeconds?.let { seconds ->
                val time = when {
                    seconds >= 3600 -> "${seconds / 3600} 小时 ${seconds / 60 % 60} 分钟"
                    seconds >= 60 -> "${seconds / 60} 分钟"
                    else -> "${seconds.coerceAtLeast(1)} 秒"
                }
                Text("预计还需 $time", color = TrialInk, fontSize = 13.sp)
            }
        } else {
            Button(onClick = onStart, enabled = !feed.checking && !importing && hasSources) {
                Text(if (checking) "核对中" else if (partial) "继续扫描" else if (done > 0) "增量更新" else "开始扫描")
            }
            if (!checking && wd > 0 && onImportTags != null) {
                TextButton(onClick = onImportTags, enabled = !importing,
                    colors = ButtonDefaults.textButtonColors(contentColor = TrialAccent)) {
                    Text(if (importing) "正在补充…" else "补充 WD 标签")
                }
            }
        }
    }
}

@Composable
private fun HeartAlbumPicker(
    albums: Map<String, Int>,
    sources: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf(sources.toSet()) }
    val names = remember(albums, query) {
        albums.keys.filter { it.contains(query.trim(), ignoreCase = true) }.sorted()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("推荐来源 · 已选 ${draft.size} 个") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                    label = { Text("查找相册") }, singleLine = true)
                if (names.isEmpty()) Text(if (albums.isEmpty()) "暂无可用相册" else "没有匹配的相册",
                    Modifier.padding(vertical = 12.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(names, key = { it }) { name ->
                        val checked = name in draft
                        Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { include ->
                            draft = if (include) draft + name else draft - name
                        }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text(name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${albums.getValue(name)} 张", fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(draft.intersect(albums.keys)) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
