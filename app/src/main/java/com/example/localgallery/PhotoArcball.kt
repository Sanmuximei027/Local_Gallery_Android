package com.example.localgallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PhotoArcball(analysis: PhotoAnalysis, onClose: () -> Unit, modifier: Modifier = Modifier) {
    if (analysis.selectedBox == null) return
    DisposableEffect(analysis) {
        onDispose { analysis.arcballBounds = null }
    }
    Column(modifier.width(114.dp).analysisPanel().padding(horizontal = 5.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(31.dp).padding(start = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("空间旋转", color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose, modifier = Modifier.size(31.dp)) {
                Icon(Icons.Default.Close, "收起轨迹球", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        Canvas(
            Modifier.size(94.dp).semantics { contentDescription = "空间旋转轨迹球" }
                .onGloballyPositioned { analysis.arcballBounds = it.boundsInRoot() }
        ) {
            val radius = size.minDimension * 0.44f
            val ring = Color.White.copy(alpha = 0.42f)
            val line = 1.dp.toPx()
            drawCircle(Color(0xFF24222B), radius)
            drawCircle(ring, radius, style = Stroke(line))
            drawOval(ring, center - Offset(radius, radius / 2), Size(radius * 2, radius), style = Stroke(line))
            drawOval(ring, center - Offset(radius / 2, radius), Size(radius, radius * 2), style = Stroke(line))
            val box = analysis.selectedBox ?: return@Canvas
            val orientation = BoxQuaternion.aroundZ(box.screenRoll + analysis.rotation) * box.spatialOrientation()
            val axes = listOf(
                BoxVector(1f, 0f, 0f) to Color(0xFFFF6B70),
                BoxVector(0f, 1f, 0f) to Color(0xFF64DF95),
                BoxVector(0f, 0f, 1f) to Color(0xFF56E7FF)
            )
            for ((axis, color) in axes) {
                val end = orientation.rotate(axis)
                val head = center + Offset(end.x, end.y) * (radius * 0.76f)
                drawLine(color, center, head, 1.5.dp.toPx(), StrokeCap.Round)
                drawCircle(color, 2.4.dp.toPx(), head)
            }
        }
    }
}

internal class ArcballDrag(
    private val box: PhotoBox,
    private val bounds: Rect,
    photoRotation: Int,
    start: Offset
) {
    private val radius = bounds.minDimension * 0.44f
    private val frame = BoxQuaternion.aroundZ(box.screenRoll + photoRotation)
    private var previous = (start - bounds.center) / radius
    private var orientation = box.spatialOrientation()

    fun update(position: Offset): PhotoBox? {
        val point = (position - bounds.center) / radius
        if (point == previous) return null
        val delta = BoxQuaternion.arcball(previous, point)
        orientation = (frame.inverse() * delta * frame * orientation).normalized()
        previous = point
        return box.copy(orientation = orientation)
    }
}
