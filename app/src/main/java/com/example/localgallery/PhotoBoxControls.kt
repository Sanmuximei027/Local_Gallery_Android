package com.example.localgallery

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal enum class BoxGripType { Corner, Width, Height, Roll }
internal data class BoxGrip(val type: BoxGripType, val position: Offset, val sign: Float = 1f)

internal class BoxControls(projected: ProjectedBox, plane: PhotoPlane, density: Float) {
    private val center = plane.toScreen(projected.center)
    private val angle = projected.box.screenRoll + plane.rotation
    private val inFrame = projected.vertices.map { (plane.toScreen(it.point) - center).rotateBy(-angle) }
    private val minimum = 25f * density
    private val gap = 5f * density
    private val halfWidth = maxOf(minimum, inFrame.maxOf { abs(it.x) } + gap)
    private val halfHeight = maxOf(minimum, inFrame.maxOf { abs(it.y) } + gap)
    private val topMiddle = point(0f, -halfHeight)
    private val touchRadius = 18f * density

    private fun point(x: Float, y: Float) = center + Offset(x, y).rotateBy(angle)

    val grips = listOf(
        BoxGrip(BoxGripType.Corner, point(-halfWidth, -halfHeight)),
        BoxGrip(BoxGripType.Corner, point(halfWidth, -halfHeight)),
        BoxGrip(BoxGripType.Corner, point(halfWidth, halfHeight)),
        BoxGrip(BoxGripType.Corner, point(-halfWidth, halfHeight)),
        BoxGrip(BoxGripType.Width, point(-halfWidth, 0f), -1f),
        BoxGrip(BoxGripType.Width, point(halfWidth, 0f)),
        BoxGrip(BoxGripType.Height, topMiddle, -1f),
        BoxGrip(BoxGripType.Height, point(0f, halfHeight)),
        BoxGrip(BoxGripType.Roll, point(0f, -halfHeight - 25f * density))
    )

    fun hit(position: Offset): BoxGrip? = grips.minByOrNull {
        (it.position - position).getDistanceSquared()
    }?.takeIf { (it.position - position).getDistanceSquared() <= touchRadius * touchRadius }

    fun draw(scope: DrawScope) = with(scope) {
        val border = Color.White.copy(alpha = 0.6f)
        val stroke = 1.dp.toPx()
        val radius = 4.dp.toPx()
        val corners = grips.take(4)
        corners.forEachIndexed { index, corner ->
            drawLine(border, corner.position, corners[(index + 1) % 4].position, stroke)
        }
        drawLine(border, topMiddle, grips.last().position, stroke, StrokeCap.Round)
        grips.forEach { grip ->
            val size = if (grip.type == BoxGripType.Roll) radius * 1.4f else radius
            val fill = if (grip.type == BoxGripType.Corner) Color.White else Color(0xFF1A1920)
            drawCircle(fill, size, grip.position)
            drawCircle(
                if (grip.type == BoxGripType.Corner) Color(0xFF1A1920) else Color.White,
                size, grip.position, style = Stroke(stroke)
            )
        }
    }

    fun transformBox(box: PhotoBox, grip: BoxGrip, start: Offset, end: Offset, plane: PhotoPlane): PhotoBox {
        val delta = end - start
        return when (grip.type) {
            BoxGripType.Corner -> {
                val radial = grip.position - center
                val ratio = 1f + (delta.x * radial.x + delta.y * radial.y) / radial.getDistanceSquared()
                box.copy(dimensions = box.dimensions.scaled(box.dimensions.scaleLimit(ratio)))
            }
            BoxGripType.Width, BoxGripType.Height -> {
                val localDelta = delta.rotateBy(-angle) / plane.pixelsPerUnit
                val axis = if (grip.type == BoxGripType.Width) BoxAxis.X else BoxAxis.Y
                val component = if (axis == BoxAxis.X) localDelta.x else localDelta.y
                val direction = if (axis == BoxAxis.X) BoxVector(1f, 0f, 0f) else BoxVector(0f, 1f, 0f)
                val projected = box.spatialOrientation().rotate(direction)[axis]
                val change = 2f * grip.sign * component / abs(projected).coerceAtLeast(0.4f)
                val value = (box.dimensions[axis] + change).coerceIn(MinBoxSize, MaxBoxSize)
                box.copy(dimensions = box.dimensions.with(axis, value))
            }
            BoxGripType.Roll -> {
                val first = grip.position - center
                val last = first + delta
                val turn = atan2(last.y, last.x) - atan2(first.y, first.x)
                box.copy(screenRoll = normalizeBoxAngle(box.screenRoll + Math.toDegrees(turn.toDouble()).toFloat()))
            }
        }
    }
}

internal fun Offset.rotateBy(degrees: Float): Offset {
    val angle = Math.toRadians(degrees.toDouble())
    val c = cos(angle).toFloat()
    val s = sin(angle).toFloat()
    return Offset(x * c - y * s, x * s + y * c)
}

internal fun boxDraftRect(plane: PhotoPlane, start: Offset, end: Offset): Rect {
    val a = plane.toScreen(plane.clamp(plane.toPhoto(start)))
    val b = plane.toScreen(plane.clamp(plane.toPhoto(end)))
    return Rect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
}
