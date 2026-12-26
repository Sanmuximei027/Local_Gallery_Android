package com.example.localgallery

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal data class BoxQuaternion(val w: Float, val x: Float, val y: Float, val z: Float) {
    operator fun times(other: BoxQuaternion) = BoxQuaternion(
        w * other.w - x * other.x - y * other.y - z * other.z,
        w * other.x + x * other.w + y * other.z - z * other.y,
        w * other.y - x * other.z + y * other.w + z * other.x,
        w * other.z + x * other.y - y * other.x + z * other.w
    )

    fun inverse() = BoxQuaternion(w, -x, -y, -z)

    fun normalized(): BoxQuaternion {
        val length = sqrt(w * w + x * x + y * y + z * z)
        if (!length.isFinite() || length < 0.00001f) return Identity
        return BoxQuaternion(w / length, x / length, y / length, z / length)
    }

    fun rotate(vector: BoxVector): BoxVector {
        val axis = BoxVector(x, y, z)
        val cross = axis.cross(vector)
        return vector + (cross.scaled(w) + axis.cross(cross)).scaled(2f)
    }

    fun eulerAngles(): BoxVector {
        val localX = rotate(BoxVector(1f, 0f, 0f))
        val localY = rotate(BoxVector(0f, 1f, 0f))
        val localZ = rotate(BoxVector(0f, 0f, 1f))
        val sine = -localX.z.coerceIn(-1f, 1f)
        val yAngle = asin(sine)
        if (abs(sine) > 0.999999f) {
            return BoxVector(degrees(atan2(-localZ.y, localY.y)), degrees(yAngle), 0f)
        }
        return BoxVector(degrees(atan2(localY.z, localZ.z)), degrees(yAngle), degrees(atan2(localX.y, localX.x)))
    }

    companion object {
        val Identity = BoxQuaternion(1f, 0f, 0f, 0f)

        fun aroundZ(angle: Float): BoxQuaternion {
            val half = Math.toRadians(angle.toDouble()) / 2
            return BoxQuaternion(cos(half).toFloat(), 0f, 0f, sin(half).toFloat())
        }

        // Preserve the X, then Y, then Z rotation used by existing analysis files.
        fun fromEuler(angles: BoxVector): BoxQuaternion {
            val x = Math.toRadians(angles.x.toDouble()) / 2
            val y = Math.toRadians(angles.y.toDouble()) / 2
            return (aroundZ(angles.z) * BoxQuaternion(cos(y).toFloat(), 0f, sin(y).toFloat(), 0f) *
                BoxQuaternion(cos(x).toFloat(), sin(x).toFloat(), 0f, 0f)).normalized()
        }

        fun arcball(previous: Offset, next: Offset): BoxQuaternion {
            val start = onSphere(previous)
            val end = onSphere(next)
            val alignment = start.dot(end)
            if (alignment < -0.99999f) {
                val reference = if (abs(start.x) < 0.8f) BoxVector(1f, 0f, 0f) else BoxVector(0f, 1f, 0f)
                val axis = start.cross(reference)
                return BoxQuaternion(0f, axis.x, axis.y, axis.z).normalized()
            }
            val cross = start.cross(end)
            return BoxQuaternion(1f + alignment, cross.x, cross.y, cross.z).normalized()
        }

        private fun onSphere(point: Offset): BoxVector {
            val squared = point.getDistanceSquared()
            if (squared <= 1f) return BoxVector(point.x, point.y, sqrt(1f - squared))
            val length = sqrt(squared)
            return BoxVector(point.x / length, point.y / length, 0f)
        }
    }
}

private fun degrees(radians: Float) = Math.toDegrees(radians.toDouble()).toFloat()
