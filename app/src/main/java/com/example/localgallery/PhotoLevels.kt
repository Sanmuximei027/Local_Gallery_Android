package com.example.localgallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal enum class ToneMode { Original, Gray, Grouped }

internal const val MaxToneCount = 16

internal data class PhotoLevels(
    val mode: ToneMode = ToneMode.Original,
    val count: Int = 2,
    val split: Int = 128,
    val low: Int = 85,
    val high: Int = 170
) {
    val grouped get() = mode == ToneMode.Grouped

    fun withCount(value: Int) = copy(mode = ToneMode.Grouped, count = value.coerceIn(1, MaxToneCount))

    fun withRange(range: ClosedFloatingPointRange<Float>): PhotoLevels {
        val start = range.start.roundToInt().coerceIn(1, 254)
        val end = range.endInclusive.roundToInt().coerceIn(2, 255)
        // Keep one gray value even when a thumb reaches its neighbor.
        return when {
            start < end -> copy(low = start, high = end)
            start != low -> copy(low = end - 1, high = end)
            else -> copy(low = start, high = start + 1)
        }
    }

    fun filters(): List<ColorFilter> = when (mode) {
        ToneMode.Original -> emptyList()
        ToneMode.Gray -> listOf(ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }))
        ToneMode.Grouped -> when (count) {
            1 -> listOf(ColorFilter.colorMatrix(ColorMatrix().apply {
                setToScale(0f, 0f, 0f, 1f)
                for (channel in 0..2) this[channel, 4] = 128f
            }))
            2 -> listOf(thresholdFilter(split, split))
            3 -> listOf(thresholdFilter(low, high), grayMix(0.5f, 0.5f, 0f))
            else -> evenToneFilters(count)
        }
    }
}

// Each channel compares the same luminance with a different cutoff. The image
// draw clamps the result before the next pass, leaving alpha and overlays alone.
private fun thresholdFilter(low: Int, high: Int): ColorFilter {
    val matrix = ColorMatrix()
    val gain = 2048f
    for (channel in 0..2) {
        val threshold = if (channel == 0) low else high
        matrix[channel, 0] = 0.213f * gain
        matrix[channel, 1] = 0.715f * gain
        matrix[channel, 2] = 0.072f * gain
        matrix[channel, 4] = 127.5f - (threshold - 0.5f) * gain
    }
    return ColorFilter.colorMatrix(matrix)
}

private fun grayMix(red: Float, green: Float, blue: Float): ColorFilter {
    val matrix = ColorMatrix()
    for (channel in 0..2) {
        matrix[channel, 0] = red
        matrix[channel, 1] = green
        matrix[channel, 2] = blue
    }
    return ColorFilter.colorMatrix(matrix)
}

// Use the same GPU color matrices on Android 8+ including animated images.
// Scale luma into count equal bins of 16 byte values. An 8-bit layer rounds
// the result, so subtract half a unit to put each boundary between samples.
private fun evenToneFilters(count: Int): List<ColorFilter> = buildList {
    val scale = count / 16f
    add(ColorFilter.colorMatrix(ColorMatrix().apply {
        setToScale(0f, 0f, 0f, 1f)
        this[0, 0] = 0.213f * scale
        this[0, 1] = 0.715f * scale
        this[0, 2] = 0.072f * scale
        this[0, 4] = (scale - 1f) / 2f
    }))

    // Binary search the bin. R keeps luma, G is the last comparison (0/255),
    // B accumulates the lower bound. Each layer clamps the new G to a byte.
    var previous = 0f
    var step = Integer.highestOneBit(count - 1) * 16
    while (step >= 16) {
        add(ColorFilter.colorMatrix(ColorMatrix().apply {
            this[2, 1] = previous / 255f
            this[1, 0] = 255f
            this[1, 1] = -previous
            this[1, 2] = -255f
            this[1, 4] = -255f * (step - 1)
        }))
        previous = step.toFloat()
        step /= 2
    }
    val interval = 255f / (count - 1)
    add(grayMix(0f, interval / 255f, interval / 16f))
}

internal fun Modifier.applyToneLayers(filters: List<ColorFilter>): Modifier {
    // Coil applies the first filter. Save the rest outside-in to keep the
    // clamping between passes and leave photo annotations untouched.
    if (filters.size <= 1) return this
    return drawWithCache {
        val paints = filters.drop(1).asReversed().map { Paint().apply { colorFilter = it } }
        val bounds = Rect(0f, 0f, size.width, size.height)
        onDrawWithContent {
            val canvas = drawContext.canvas
            paints.forEach { canvas.saveLayer(bounds, it) }
            drawContent()
            repeat(paints.size) { canvas.restore() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoLevelsPanel(
    levels: PhotoLevels, onChange: (PhotoLevels) -> Unit, onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val paper = Color(0xFFF8F3EA)
    val red = Color(0xFFE22327)
    val shape = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)
    val colors = SliderDefaults.colors(thumbColor = paper, activeTrackColor = red,
        inactiveTrackColor = paper.copy(alpha = 0.34f))
    Column(modifier.widthIn(max = 430.dp).fillMaxWidth().clip(shape)
        .background(Color(0xFF1A1920).copy(alpha = 0.92f))
        .border(1.dp, paper.copy(alpha = 0.52f), shape)
        .padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (levels.grouped) "${levels.count} 阶" else "色阶",
                fontWeight = FontWeight.Black, color = paper, fontSize = 16.sp)
            Spacer(Modifier.width(12.dp))
            Text(when {
                levels.mode == ToneMode.Original -> "原图"
                levels.mode == ToneMode.Gray -> "连续灰度"
                levels.count == 1 -> "单色中灰"
                levels.count == 2 -> "阈值  ${levels.split}"
                levels.count == 3 -> "分界  ${levels.low}  /  ${levels.high}"
                else -> "等分明度"
            }, color = paper, fontSize = 13.sp, modifier = Modifier.weight(1f))
            if (levels.grouped && levels.count in 2..3) {
                IconButton(onClick = {
                    val defaults = PhotoLevels()
                    onChange(if (levels.count == 2) levels.copy(split = defaults.split)
                        else levels.copy(low = defaults.low, high = defaults.high))
                }) { Icon(Icons.Default.RestartAlt, "重置当前阈值", tint = paper) }
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "收起色阶", tint = paper) }
        }
        if (levels.grouped) {
            ToneStrip(levels, paper)
            when (levels.count) {
                2 -> Slider(value = levels.split.toFloat(), valueRange = 1f..255f,
                    onValueChange = { onChange(levels.copy(split = it.roundToInt())) },
                    modifier = Modifier.semantics { contentDescription = "二分阈值" }, colors = colors)
                3 -> RangeSlider(value = levels.low.toFloat()..levels.high.toFloat(), valueRange = 1f..255f,
                    onValueChange = { onChange(levels.withRange(it)) }, colors = colors)
            }
        }
        // Anchor the stepper above the presets so it stays under the finger
        // when the threshold controls appear or disappear during a drag.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("阶数", color = paper, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = { onChange(levels.withCount(levels.count - 1)) },
                enabled = levels.count > 1) {
                Icon(Icons.Default.Remove, "减少色阶", tint = if (levels.count > 1) paper else paper.copy(alpha = 0.3f))
            }
            Slider(value = levels.count.toFloat(), valueRange = 1f..MaxToneCount.toFloat(),
                steps = MaxToneCount - 2, colors = colors,
                onValueChange = { onChange(levels.withCount(it.roundToInt())) },
                modifier = Modifier.weight(1f).semantics { contentDescription = "色阶数量" })
            IconButton(onClick = { onChange(levels.withCount(levels.count + 1)) },
                enabled = levels.count < MaxToneCount) {
                Icon(Icons.Default.Add, "增加色阶", tint = if (levels.count < MaxToneCount) paper else paper.copy(alpha = 0.3f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                "原图" to levels.copy(mode = ToneMode.Original),
                "去色" to levels.copy(mode = ToneMode.Gray),
                "二分" to levels.withCount(2),
                "黑白灰" to levels.withCount(3)
            ).forEach { (title, preset) ->
                val selected = levels == preset
                Box(Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(selected, role = Role.Tab, onClick = { onChange(preset) })
                    .padding(vertical = 5.dp).clip(RoundedCornerShape(50))
                    .background(if (selected) red else Color.White.copy(alpha = 0.09f))
                    .padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text(title, color = paper, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun ToneStrip(levels: PhotoLevels, paper: Color) {
    val shape = RoundedCornerShape(50)
    Canvas(Modifier.fillMaxWidth().height(10.dp).padding(horizontal = 4.dp)
        .clip(shape).border(1.dp, paper.copy(alpha = 0.5f), shape)) {
        var left = 0f
        repeat(levels.count) { index ->
            val end = when {
                index == levels.count - 1 -> 1f
                levels.count == 2 -> levels.split / 256f
                levels.count == 3 -> (if (index == 0) levels.low else levels.high) / 256f
                else -> (index + 1f) / levels.count
            }
            val right = (size.width * end).roundToInt().toFloat()
            val value = if (levels.count == 1) 0.5f else index.toFloat() / (levels.count - 1)
            drawRect(Color(value, value, value), Offset(left, 0f), Size(right - left, size.height))
            left = right
        }
    }
}
