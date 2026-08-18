package com.example.localgallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlin.math.roundToInt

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
                }
                // 🌟 全屏看图：模糊背景填充未覆盖区域
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("全屏看图模糊背景", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "全屏查看图片时，未覆盖区域透出同图模糊背景",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
        }
    }
}
