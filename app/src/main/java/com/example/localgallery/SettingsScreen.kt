package com.example.localgallery

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlin.math.roundToInt

// =========================================================================
// 页面 5：设置页 (动图预览 / 视频预览 / 幻灯片 / 相册封面 / 网格排布 / 文件树)
// =========================================================================
@Composable
fun SettingsScreen(
    viewModel: GalleryViewModel,
    navController: NavHostController,
    contentPadding: PaddingValues = PaddingValues()
) {
    val context = LocalContext.current
    val returnFromSettings = {
        if (navController.currentBackStackEntry?.destination?.route == "settings") {
            navController.popBackStack()
        }
    }
    BackHandler(onBack = returnFromSettings)
    var sourceDialogMode by remember { mutableStateOf<DiscoveryMode?>(null) }
    val wallpaperLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val persisted = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (persisted) viewModel.setCustomWallpaper(context, uri.toString())
        }
    }
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Color(0xFFE22327),
        onPrimary = Color.White,
        background = Color(0xFFF8F3EA),
        onBackground = Color(0xFF1A1920),
        surface = Color(0xFFF8F3EA),
        onSurface = Color(0xFF1A1920),
        onSurfaceVariant = Color(0xFF655E60),
        outlineVariant = Color(0xFFD9D0CB)
    )) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        Box(Modifier.fillMaxWidth().height(98.dp).background(Color(0xFFF8F3EA))) {
            Canvas(Modifier.fillMaxSize()) {
                val blackBanner = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width * 0.79f, 0f)
                    lineTo(size.width * 0.68f, size.height * 0.78f)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(blackBanner, Color(0xFF1A1920))
                val redSlash = Path().apply {
                    moveTo(size.width * 0.77f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width * 0.94f, size.height * 0.69f)
                    lineTo(size.width * 0.70f, size.height * 0.34f)
                    close()
                }
                drawPath(redSlash, Color(0xFFE22327))
            }
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 11.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = returnFromSettings) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回",
                        tint = Color.White)
                }
                Text("设置", color = Color.White, fontSize = 30.sp,
                    fontWeight = FontWeight.Black)
            }
            Text("PIC / HUB     CONTROL", color = Color.White.copy(alpha = 0.78f),
                fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 62.dp, bottom = 12.dp))
        }

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                SettingsGroupTitle("外观与沉浸")
                CollapsibleSetting(
                    title = "界面背景与称呼",
                    description = "设置侧栏名称、背景图片和新界面的底色浓度"
                ) {
                    OutlinedTextField(
                        value = viewModel.hubDisplayName,
                        onValueChange = viewModel::updateHubDisplayName,
                        label = { Text("侧栏显示名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { wallpaperLauncher.launch(arrayOf("image/*")) }) {
                            Text("选择背景图")
                        }
                        if (viewModel.customWallpaperUri != null) {
                            TextButton(onClick = { viewModel.setCustomWallpaper(context, null) }) {
                                Text("清除背景图")
                            }
                        }
                    }
                    Text("界面底色不透明度 ${(viewModel.hubSurfaceOpacity * 100).roundToInt()}%")
                    Slider(
                        value = viewModel.hubSurfaceOpacity,
                        onValueChange = viewModel::updateHubSurfaceOpacity,
                        valueRange = 0f..1f
                    )
                    Text("底边栏不透明度 ${(viewModel.hubBottomBarOpacity * 100).roundToInt()}%")
                    Slider(
                        value = viewModel.hubBottomBarOpacity,
                        onValueChange = viewModel::updateHubBottomBarOpacity,
                        valueRange = 0f..1f
                    )
                    Text("选择背景图后，调到 0% 可让页面与底边栏完全透出背景。")
                }

                CollapsibleSetting(
                    title = "滚动边缘融合",
                    description = "照片滑过网格上下边缘时，与背景逐渐融合"
                ) {
                    Text("融合强度 ${(viewModel.hubEdgeFadeStrength * 100).roundToInt()}%")
                    Slider(
                        value = viewModel.hubEdgeFadeStrength,
                        onValueChange = viewModel::updateHubEdgeFadeStrength,
                        valueRange = 0f..1f
                    )
                    Text("只在滑动时出现；停住后消失。0% 为关闭。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                SettingsGroupTitle("发现与收藏")
                CollapsibleSetting(
                    title = "浏览来源相册",
                    description = "分别选择每日推荐、随机照片和心动模式可以使用的相册"
                ) {
                    val albums = viewModel.categorizedImages.keys.toList().sorted()
                    DiscoveryMode.entries.forEach { mode ->
                        val selectedCount = albums.count { viewModel.isDiscoveryAlbumIncluded(mode, it) }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(mode.displayName(), fontWeight = FontWeight.Bold)
                                Text("已启用 $selectedCount / ${albums.size} 个相册",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { sourceDialogMode = mode }) { Text("选择") }
                        }
                    }
                }

                SettingsGroupTitle("播放与查看")
                // 🌟 普通开关行
                SwitchSettingRow(
                    title = "动图预览",
                    description = "首页及其他网格按此开关预览 GIF；GIF 专页始终播放",
                    checked = viewModel.gifPreviewEnabled,
                    onCheckedChange = { viewModel.updateGifPreviewEnabled(it) }
                )

                // 🌟 视频预览模式选择（可收起，避免占空间）
                CollapsibleSetting(
                    title = "视频预览模式",
                    description = "在相册网格中直接预览视频，不点开也能看到画面在动"
                ) {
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

                // 🌟 相册幻灯片：相册页闲置后全屏随机轮播图片
                CollapsibleSetting(
                    title = "相册幻灯片",
                    description = "相册页闲置后自动全屏随机轮播图片，轻触退出"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("启用幻灯片", style = MaterialTheme.typography.bodyMedium)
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
                    }
                }

                // 🌟 全屏看图：模糊背景填充未覆盖区域
                CollapsibleSetting(
                    title = "全屏看图模糊背景",
                    description = "全屏查看图片时，未覆盖区域透出同图模糊背景"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("启用模糊背景", style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(
                            checked = viewModel.pagerBlurEnabled,
                            onCheckedChange = { viewModel.updatePagerBlurEnabled(it) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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

                SettingsGroupTitle("相册与布局")
                // 🌟 相册封面：自定义封面 + 磨砂模糊度
                CollapsibleSetting(
                    title = "相册封面",
                    description = "自定义相册封面，并调节首页封面的磨砂模糊度"
                ) {
                    SwitchSettingRow(
                        title = "自定义封面",
                        description = "长按首页相册或相册详情页的图片即可设为封面",
                        checked = viewModel.customCoverEnabled,
                        onCheckedChange = { viewModel.updateCustomCoverEnabled(it) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("封面模糊度", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${viewModel.coverBlurRadiusPx} px",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = viewModel.coverBlurRadiusPx.toFloat(),
                        onValueChange = { viewModel.updateCoverBlurRadius(it.roundToInt()) },
                        valueRange = 0f..80f,
                        steps = 7
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.weight(1f))
                        Text("80", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // 🌟 首页网格排布：列数 + 间距
                CollapsibleSetting(
                    title = "首页网格排布",
                    description = "调节首页相册网格的列数与间距（有松有紧）"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("网格列数", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${viewModel.gridColumns} 列",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = viewModel.gridColumns.toFloat(),
                        onValueChange = { viewModel.updateGridColumns(it.roundToInt()) },
                        valueRange = 2f..5f,
                        steps = 2
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("2", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.weight(1f))
                        Text("5", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("网格间距", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${viewModel.gridSpacingDp} dp",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = viewModel.gridSpacingDp.toFloat(),
                        onValueChange = { viewModel.updateGridSpacing(it.roundToInt()) },
                        valueRange = 4f..24f,
                        steps = 4
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("4", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.weight(1f))
                        Text("24", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

        }
        sourceDialogMode?.let { mode ->
            SourceAlbumDialog(
                mode = mode,
                albumNames = viewModel.categorizedImages.keys.toList().sorted(),
                excluded = viewModel.excludedDiscoveryAlbums[mode].orEmpty(),
                onToggle = { name, included -> viewModel.setDiscoveryAlbumIncluded(mode, name, included) },
                onSetAll = { names, included -> viewModel.setAllDiscoveryAlbumsIncluded(mode, names, included) },
                onDismiss = { sourceDialogMode = null }
            )
        }
    }
    }
    }
}

@Composable
private fun SettingsGroupTitle(title: String) {
    Row(Modifier.fillMaxWidth().padding(start = 2.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.width(5.dp).height(23.dp).background(MaterialTheme.colorScheme.primary))
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onBackground)
    }
}

private fun DiscoveryMode.displayName(): String = when (this) {
    DiscoveryMode.DAILY -> "每日推荐"
    DiscoveryMode.RANDOM -> "随机照片"
    DiscoveryMode.HEART -> "心动模式"
}

@Composable
private fun SourceAlbumDialog(
    mode: DiscoveryMode,
    albumNames: List<String>,
    excluded: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onSetAll: (List<String>, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember(mode) { mutableStateOf("") }
    val visibleNames = remember(albumNames, query) {
        albumNames.filter { it.contains(query.trim(), ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${mode.displayName()}来源相册") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("查找相册") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row {
                    TextButton(onClick = { onSetAll(visibleNames, true) }, enabled = visibleNames.isNotEmpty()) {
                        Text("启用筛选结果")
                    }
                    TextButton(onClick = { onSetAll(visibleNames, false) }, enabled = visibleNames.isNotEmpty()) {
                        Text("排除筛选结果")
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(visibleNames, key = { it }) { name ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                onToggle(name, name in excluded)
                            }.padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = name !in excluded,
                                onCheckedChange = { onToggle(name, it) }
                            )
                            Text(name, maxLines = 2, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } }
    )
}

// 🌟 通用开关设置行
@Composable
private fun SwitchSettingRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = CutCornerShape(topEnd = 15.dp, bottomStart = 11.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(4.dp).height(34.dp)
            .background(MaterialTheme.colorScheme.primary))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    }
}

// 🌟 可收起的设置区块
@Composable
private fun CollapsibleSetting(
    title: String,
    description: String,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "settingArrow"
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = CutCornerShape(topEnd = 15.dp, bottomStart = 11.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CutCornerShape(topEnd = 8.dp, bottomStart = 6.dp))
            .clickable { expanded = !expanded }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(4.dp).height(34.dp)
            .background(MaterialTheme.colorScheme.primary))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = if (expanded) "收起${title}设置" else "展开${title}设置",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.graphicsLayer { rotationZ = arrowRotation }
        )
    }
    AnimatedVisibility(visible = expanded) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
            content()
        }
    }
    }
    }
}
