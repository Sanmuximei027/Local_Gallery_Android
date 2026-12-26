package com.example.localgallery

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

internal enum class BoxAxis { X, Y, Z }

internal data class BoxVector(val x: Float, val y: Float, val z: Float) {
    operator fun get(axis: BoxAxis) = when (axis) {
        BoxAxis.X -> x
        BoxAxis.Y -> y
        BoxAxis.Z -> z
    }

    fun with(axis: BoxAxis, value: Float) = when (axis) {
        BoxAxis.X -> copy(x = value)
        BoxAxis.Y -> copy(y = value)
        BoxAxis.Z -> copy(z = value)
    }

    fun scaled(factor: Float) = BoxVector(x * factor, y * factor, z * factor)
    operator fun plus(other: BoxVector) = BoxVector(x + other.x, y + other.y, z + other.z)
    fun dot(other: BoxVector) = x * other.x + y * other.y + z * other.z
    fun cross(other: BoxVector) = BoxVector(
        y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x
    )

    fun scaleLimit(factor: Float): Float {
        val upper = MaxBoxSize / maxOf(x, y, z)
        return factor.coerceIn((MinBoxSize / minOf(x, y, z)).coerceAtMost(upper), upper)
    }
}

internal const val MinBoxSize = 0.025f
internal const val MaxBoxSize = 2f

internal data class PhotoBox(
    val id: Long,
    val center: PhotoPoint,
    val dimensions: BoxVector = BoxVector(0.22f, 0.22f, 0.22f),
    val rotation: BoxVector = BoxVector(-20f, 27f, 0f),
    val color: Int = 0xFFFFBC4A.toInt(),
    val opacity: Float = 0.86f,
    val solid: Boolean = false,
    val orientation: BoxQuaternion? = null,
    val screenRoll: Float = 0f
) {
    fun spatialOrientation(): BoxQuaternion = orientation?.normalized() ?: BoxQuaternion.fromEuler(rotation)
    fun spatialAngles(): BoxVector = orientation?.normalized()?.eulerAngles() ?: rotation

    fun withSpatialAngle(axis: BoxAxis, angle: Float): PhotoBox {
        val angles = spatialAngles().with(axis, angle)
        return copy(rotation = angles, orientation = null)
    }
}

internal data class BoxVertex(val point: Offset, val depth: Float)

private val BoxFaces = listOf(
    listOf(0, 3, 2, 1), listOf(4, 5, 6, 7), listOf(0, 1, 5, 4),
    listOf(3, 7, 6, 2), listOf(0, 4, 7, 3), listOf(1, 2, 6, 5)
)

private val BoxEdges = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 0, 4 to 5, 5 to 6, 6 to 7, 7 to 4,
    0 to 4, 1 to 5, 2 to 6, 3 to 7
)

internal fun PhotoBox.projectVertices(): List<BoxVertex> {
    val composed = BoxQuaternion.aroundZ(screenRoll) * spatialOrientation()
    return (0..7).map { index ->
        val x = dimensions.x / 2 * if (index % 4 in 1..2) 1 else -1
        val y = dimensions.y / 2 * if (index % 4 >= 2) 1 else -1
        val z = dimensions.z / 2 * if (index >= 4) 1 else -1
        val rotated = composed.rotate(BoxVector(x, y, z))
        BoxVertex(Offset(center.x + rotated.x, center.y + rotated.y), rotated.z)
    }
}

internal class ProjectedBox(val box: PhotoBox) {
    val vertices = box.projectVertices()
    val center = Offset(box.center.x, box.center.y)
    private val solidFaces = if (box.solid) {
        BoxFaces.sortedBy { face -> face.sumOf { vertices[it].depth.toDouble() } }.map { face ->
            Path().apply {
                val first = vertices[face.first()].point
                moveTo(first.x, first.y)
                face.drop(1).forEach { index ->
                    val point = vertices[index].point
                    lineTo(point.x, point.y)
                }
                close()
            }
        }
    } else emptyList()

    fun hit(point: Offset): Boolean = BoxFaces.any { face ->
        var positive = false
        var negative = false
        for (index in face.indices) {
            val start = vertices[face[index]].point
            val end = vertices[face[(index + 1) % face.size]].point
            val cross = cross(end - start, point - start)
            positive = positive || cross > 0.000001f
            negative = negative || cross < -0.000001f
        }
        val a = vertices[face[0]].point
        val b = vertices[face[1]].point
        val c = vertices[face[2]].point
        (positive || negative) && !(positive && negative) && kotlin.math.abs(cross(b - a, c - a)) > 0.000001f
    }

    fun draw(scope: DrawScope, selected: Boolean, unitPerPixel: Float) = with(scope) {
        val tint = Color(box.color).copy(alpha = box.opacity)
        solidFaces.forEach { drawPath(it, tint.copy(alpha = tint.alpha * 0.26f)) }
        val lineWidth = unitPerPixel * if (selected) 1.5.dp.toPx() else 1.dp.toPx()
        BoxEdges.forEach { (from, to) ->
            drawLine(tint, vertices[from].point, vertices[to].point, lineWidth, StrokeCap.Round)
        }
    }

    private fun cross(a: Offset, b: Offset) = a.x * b.y - a.y * b.x
}

internal fun normalizeBoxAngle(angle: Float): Float = ((angle + 180f) % 360f + 360f) % 360f - 180f
