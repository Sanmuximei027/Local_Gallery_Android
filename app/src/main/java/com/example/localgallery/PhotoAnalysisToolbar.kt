package com.example.localgallery

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal val AnalysisPanelColor = Color(0xF51A1920)
private val SelectedColor = Color(0xFFC51E2A)
private val PanelShape = CutCornerShape(topStart = 11.dp, bottomEnd = 11.dp)

private enum class AnalysisPanel { Brush, Depth, Appearance, Precision }

private val AnalysisColors = listOf(
    "青色" to 0xFF56E7FF.toInt(), "红色" to 0xFFFF535B.toInt(), "金色" to 0xFFFFBC4A.toInt(),
    "绿色" to 0xFF64DF95.toInt(), "白色" to 0xFFFFFFFF.toInt(), "黑色" to 0xFF141419.toInt()
)

@Composable
internal fun PhotoAnalysisToolbar(
    analysis: PhotoAnalysis?,
    expanded: Boolean,
    tool: PhotoAnalysisTool,
    brush: BrushStyle,
    ready: Boolean,
    storageMessage: String?,
    arcballOpen: Boolean,
    onBrushChange: (BrushStyle) -> Unit,
    onBrushCommit: () -> Unit,
    onToolSelected: (PhotoAnalysisTool) -> Unit,
    onToggle: () -> Unit,
    onRotate: () -> Unit,
    onCreateBox: () -> Unit,
    onCenterBox: () -> Unit,
    onDuplicateBox: () -> Unit,
    onArcballToggle: () -> Unit,
    onObserve: () -> Unit,
    modifier: Modifier = Modifier
) {
    val box = analysis?.selectedBox?.takeIf { tool == PhotoAnalysisTool.Box && analysis.boxesVisible && !analysis.creatingBox }
    var panel by remember(expanded, tool, box?.id) { mutableStateOf<AnalysisPanel?>(null) }
    var showMore by remember(expanded, tool) { mutableStateOf(false) }
    var confirmClear by remember(expanded) { mutableStateOf(false) }
    var position by remember { mutableStateOf(Offset.Zero) }
    var toolbarSize by remember { mutableStateOf(IntSize.Zero) }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val leftLimit = with(density) { (configuration.screenWidthDp.dp.toPx() - toolbarSize.width - 24.dp.toPx()).coerceAtLeast(0f) }
    val upLimit = with(density) { (configuration.screenHeightDp.dp.toPx() - toolbarSize.height - 68.dp.toPx()).coerceAtLeast(0f) }
    val manipulating = analysis?.boxManipulation != null
    val controlsAlpha by animateFloatAsState(if (manipulating) 0.14f else 1f, label = "analysis controls")

    fun togglePanel(next: AnalysisPanel) {
        analysis?.commitBox()
        panel = if (panel == next) null else next
    }

    Column(
        modifier.offset {
            if (expanded) IntOffset(position.x.coerceIn(-leftLimit, 0f).roundToInt(),
                position.y.coerceIn(-upLimit, 0f).roundToInt())
            else IntOffset.Zero
        }.onSizeChanged { toolbarSize = it }.alpha(controlsAlpha),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (expanded && storageMessage != null) {
            Text(storageMessage, color = Color(0xFFFFC97F), fontSize = 12.sp,
                modifier = Modifier.analysisPanel().padding(8.dp))
        }
        if (expanded && analysis != null) {
            if (analysis.creatingBox) {
                Text("在照片上拖框", color = Color.White, fontSize = 12.sp,
                    modifier = Modifier.analysisPanel().padding(horizontal = 10.dp, vertical = 6.dp))
            }
            val currentPanel = panel
            if (currentPanel != null && (currentPanel == AnalysisPanel.Brush || box != null)) {
                Column(Modifier.widthIn(max = 288.dp).fillMaxWidth().analysisPanel().padding(horizontal = 7.dp)) {
                    PanelTitle(when (currentPanel) {
                        AnalysisPanel.Brush -> "画笔设置"
                        AnalysisPanel.Depth -> "方体厚度"
                        AnalysisPanel.Appearance -> "方体外观"
                        AnalysisPanel.Precision -> "精确编辑"
                    }) { togglePanel(currentPanel) }
                    when (currentPanel) {
                        AnalysisPanel.Brush -> BrushControls(brush, onBrushChange, onBrushCommit)
                        AnalysisPanel.Depth -> if (box != null) DimensionSlider(
                            analysis, box, BoxAxis.Z, "厚度", maxOf(0.8f, box.dimensions.z)
                        )
                        AnalysisPanel.Appearance -> if (box != null) BoxAppearance(analysis, box)
                        AnalysisPanel.Precision -> if (box != null) PreciseBoxControls(analysis, box)
                    }
                }
            }
            if (box != null) {
                Row(Modifier.analysisPanel().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    DockButton(Icons.AutoMirrored.Filled.RotateRight, "轨迹球", selected = arcballOpen, onClick = onArcballToggle)
                    DockButton(Icons.Default.Layers, "厚度", selected = panel == AnalysisPanel.Depth) { togglePanel(AnalysisPanel.Depth) }
                    DockButton(Icons.Default.ContentCopy, "复制", enabled = ready, onClick = onDuplicateBox)
                    DockButton(Icons.Default.DeleteOutline, "删除", onClick = analysis::deleteBox)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (expanded && analysis != null) {
                Row(Modifier.widthIn(max = 318.dp).analysisPanel().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(28.dp).height(46.dp).semantics { contentDescription = "移动工具栏" }
                        .pointerInput(leftLimit, upLimit) {
                            detectDragGestures { change, amount ->
                                change.consume()
                                position = Offset((position.x + amount.x).coerceIn(-leftLimit, 0f),
                                    (position.y + amount.y).coerceIn(-upLimit, 0f))
                            }
                        }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.DragIndicator, contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                    }
                    DockButton(if (tool == PhotoAnalysisTool.Eraser) Icons.AutoMirrored.Filled.Backspace else Icons.Default.Brush,
                        "画笔", selected = tool == PhotoAnalysisTool.Brush || tool == PhotoAnalysisTool.Eraser) {
                        onToolSelected(PhotoAnalysisTool.Brush)
                    }
                    DockButton(Icons.Default.ViewInAr, "方体", selected = tool == PhotoAnalysisTool.Box) {
                        onToolSelected(PhotoAnalysisTool.Box)
                    }
                    DockButton(if (analysis.creatingBox) Icons.Default.Close else Icons.Default.AddBox,
                        if (analysis.creatingBox) "取消拖框" else "添加方体", enabled = ready,
                        selected = analysis.creatingBox, onClick = onCreateBox)
                    DockButton(Icons.AutoMirrored.Filled.Undo, "撤销", enabled = analysis.canUndo, onClick = analysis::undo)
                    DockButton(Icons.AutoMirrored.Filled.Redo, "重做", enabled = analysis.canRedo, onClick = analysis::redo)
                    Box {
                        DockButton(Icons.Default.MoreHoriz, "更多", selected = showMore) { showMore = !showMore }
                        DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false },
                            containerColor = AnalysisPanelColor) {
                            fun closeAnd(action: () -> Unit) {
                                showMore = false
                                action()
                            }
                            MenuAction("观察分析") { closeAnd(onObserve) }
                            MenuAction("浏览") { closeAnd { onToolSelected(PhotoAnalysisTool.Browse) } }
                            MenuAction("擦除") { closeAnd { onToolSelected(PhotoAnalysisTool.Eraser) } }
                            if (tool == PhotoAnalysisTool.Brush) {
                                MenuAction("画笔设置") { closeAnd { togglePanel(AnalysisPanel.Brush) } }
                            }
                            if (tool == PhotoAnalysisTool.Box) {
                                MenuAction("居中添加", enabled = ready) { closeAnd(onCenterBox) }
                                if (box != null) {
                                    MenuAction("方体外观") { closeAnd { togglePanel(AnalysisPanel.Appearance) } }
                                    MenuAction("精确编辑") { closeAnd { togglePanel(AnalysisPanel.Precision) } }
                                }
                            }
                            MenuAction(if (analysis.inkVisible) "隐藏笔迹" else "显示笔迹") { closeAnd(analysis::toggleInk) }
                            MenuAction(if (analysis.boxesVisible) "隐藏方体" else "显示方体") { closeAnd(analysis::toggleBoxes) }
                            MenuAction("旋转照片", enabled = ready) { closeAnd(onRotate) }
                            MenuAction("清空笔迹", enabled = analysis.canClear) { closeAnd { confirmClear = true } }
                        }
                    }
                }
            }
            IconButton(onClick = onToggle, modifier = Modifier.size(44.dp)) {
                Box(Modifier.size(41.dp).analysisPanel(if (expanded) Color(0xFFE22327) else AnalysisPanelColor),
                    contentAlignment = Alignment.Center) {
                    Icon(if (expanded) Icons.Default.Close else Icons.Default.Brush,
                        contentDescription = if (expanded) "收起图片分析" else "图片分析",
                        tint = Color.White, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
    if (confirmClear && analysis != null) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空当前图片的笔迹？") },
            confirmButton = { TextButton(onClick = { analysis.clear(); confirmClear = false }) { Text("确认清空") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun MenuAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label, color = Color.White.copy(alpha = if (enabled) 1f else 0.4f)) },
        onClick = onClick, enabled = enabled)
}

@Composable
private fun PanelTitle(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Close, "收起$title", tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun BrushControls(brush: BrushStyle, change: (BrushStyle) -> Unit, commit: () -> Unit) {
    AnalysisPalette(brush.color, "画笔颜色") { change(brush.copy(color = it)); commit() }
    AnalysisSlider("粗细", brush.width * 1000f, 1f..28f, "${(brush.width * 1000).roundToInt()}",
        { change(brush.copy(width = it / 1000f)) }, commit)
    AnalysisSlider("透明度", brush.opacity, 0.05f..1f, "${(brush.opacity * 100).roundToInt()}%",
        { change(brush.copy(opacity = it)) }, commit)
}

@Composable
private fun BoxAppearance(analysis: PhotoAnalysis, box: PhotoBox) {
    Row {
        listOf("线框" to false, "半透明实体" to true).forEach { (title, solid) ->
            Choice(title, box.solid == solid) {
                analysis.editSelectedBox { it.copy(solid = solid) }
                analysis.commitBox()
            }
        }
    }
    AnalysisPalette(box.color, "方体颜色") { color ->
        analysis.editSelectedBox { it.copy(color = color) }
        analysis.commitBox()
    }
    AnalysisSlider("透明度", box.opacity, 0.05f..1f, "${(box.opacity * 100).roundToInt()}%",
        { opacity -> analysis.editSelectedBox { it.copy(opacity = opacity) } }, analysis::commitBox)
}

@Composable
private fun PreciseBoxControls(analysis: PhotoAnalysis, box: PhotoBox) {
    var axis by remember(box.id) { mutableStateOf(BoxAxis.X) }
    var dimensions by remember(box.id) { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        Choice("空间角度", !dimensions) { dimensions = false }
        Choice("尺寸", dimensions) { dimensions = true }
        BoxAxis.entries.forEach { candidate ->
            Choice(candidate.name, axis == candidate) { analysis.commitBox(); axis = candidate }
        }
    }
    if (dimensions) DimensionSlider(analysis, box, axis, "${axis.name} 尺寸", MaxBoxSize)
    else {
        val angle = box.spatialAngles()[axis]
        AnalysisSlider("${axis.name} 轴", angle, -180f..180f, "${angle.roundToInt()}°",
            { value -> analysis.editSelectedBox { it.withSpatialAngle(axis, value) } }, analysis::commitBox)
    }
}

@Composable
private fun DimensionSlider(analysis: PhotoAnalysis, box: PhotoBox, axis: BoxAxis, label: String, limit: Float) {
    val dimension = box.dimensions[axis]
    AnalysisSlider(label, dimension, MinBoxSize..limit, "${(dimension * 100).roundToInt()}%",
        { value -> analysis.editSelectedBox { it.copy(dimensions = it.dimensions.with(axis, value)) } }, analysis::commitBox)
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier
        .background(if (selected) SelectedColor else Color.Transparent)
        .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 9.dp, vertical = 12.dp))
}

@Composable
private fun AnalysisPalette(color: Int, title: String, onColor: (Int) -> Unit) {
    var customColor by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        for ((label, argb) in AnalysisColors) {
            Box(Modifier.size(38.dp).selectable(color == argb, role = Role.RadioButton, onClick = { onColor(argb) })
                .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(23.dp).clip(CircleShape).background(Color(argb))
                    .border(if (color == argb) 2.dp else 1.dp, Color.White.copy(alpha = 0.8f), CircleShape))
            }
        }
        IconButton(onClick = { customColor = true }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Palette, "自定义$title", tint = Color.White)
        }
    }
    if (customColor) {
        var red by remember { mutableIntStateOf(android.graphics.Color.red(color)) }
        var green by remember { mutableIntStateOf(android.graphics.Color.green(color)) }
        var blue by remember { mutableIntStateOf(android.graphics.Color.blue(color)) }
        val chosen = android.graphics.Color.rgb(red, green, blue)
        AlertDialog(
            onDismissRequest = { customColor = false },
            title = { Text(title) },
            text = {
                Column {
                    Box(Modifier.fillMaxWidth().height(30.dp).background(Color(chosen)))
                    RgbChannel("红", red) { red = it }
                    RgbChannel("绿", green) { green = it }
                    RgbChannel("蓝", blue) { blue = it }
                }
            },
            confirmButton = { TextButton(onClick = { onColor(chosen); customColor = false }) { Text("应用") } },
            dismissButton = { TextButton(onClick = { customColor = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun RgbChannel(label: String, value: Int, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(25.dp))
        Slider(value.toFloat(), { change(it.roundToInt()) }, valueRange = 0f..255f,
            modifier = Modifier.weight(1f).semantics { contentDescription = label })
    }
}

@Composable
private fun AnalysisSlider(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueLabel: String,
    onChange: (Float) -> Unit, onFinished: () -> Unit
) {
    Row(Modifier.padding(horizontal = 6.dp).height(42.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 11.sp, modifier = Modifier.width(46.dp))
        Slider(value, onChange, valueRange = range, onValueChangeFinished = onFinished,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFFFF6269),
                inactiveTrackColor = Color(0xFF5D5863)),
            modifier = Modifier.weight(1f).semantics { contentDescription = label })
        Text(valueLabel, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp).width(34.dp))
    }
}

@Composable
private fun DockButton(
    icon: ImageVector, label: String, enabled: Boolean = true, selected: Boolean = false, onClick: () -> Unit
) {
    val tint = Color.White.copy(alpha = if (enabled) 1f else 0.44f)
    Column(Modifier.size(44.dp, 46.dp).background(if (selected) SelectedColor else Color.Transparent)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Text(label, color = tint, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
    }
}

internal fun Modifier.analysisPanel(color: Color = AnalysisPanelColor) =
    shadow(5.dp, PanelShape).clip(PanelShape).background(color)
        .border(1.dp, Color.White.copy(alpha = 0.62f), PanelShape)
