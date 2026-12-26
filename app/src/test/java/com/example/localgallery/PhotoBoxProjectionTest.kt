package com.example.localgallery

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoBoxProjectionTest {
    private val box = PhotoBox(
        id = 1,
        center = PhotoPoint(0.5f, 0.8f),
        dimensions = BoxVector(0.2f, 0.4f, 0.6f),
        rotation = BoxVector(0f, 0f, 0f)
    )

    @Test
    fun depthBecomesProjectedWidthWhenRotatedAroundY() {
        val front = box.projectVertices()
        val side = box.copy(rotation = BoxVector(0f, 90f, 0f)).projectVertices()

        assertEquals(0.2f, front.maxOf { it.point.x } - front.minOf { it.point.x }, 0.0001f)
        assertEquals(0.6f, side.maxOf { it.point.x } - side.minOf { it.point.x }, 0.0001f)
        assertEquals(0.2f, side.maxOf { it.depth } - side.minOf { it.depth }, 0.0001f)
    }

    @Test
    fun selectionUsesTheRotatedFaces() {
        val projected = ProjectedBox(box.copy(rotation = BoxVector(20f, 40f, 12f)))

        assertTrue(projected.hit(Offset(0.5f, 0.8f)))
        assertFalse(projected.hit(Offset(0.1f, 0.15f)))
    }

    @Test
    fun uniformScalePreservesProportionsAtTheSizeLimit() {
        val dimensions = box.dimensions.scaled(box.dimensions.scaleLimit(99f))

        assertEquals(MaxBoxSize, dimensions.z, 0.0001f)
        assertEquals(box.dimensions.x / box.dimensions.z, dimensions.x / dimensions.z, 0.0001f)
        assertEquals(box.dimensions.y / box.dimensions.z, dimensions.y / dimensions.z, 0.0001f)
    }

    @Test
    fun savedEulerOnlyBoxKeepsItsDepthAndProjection() {
        val saved = """
            {"id":1,"center":{"x":0.5,"y":0.8},"dimensions":{"x":0.2,"y":0.4,"z":0.6},
             "rotation":{"x":0,"y":90,"z":0},"color":-17334,"opacity":0.86,"solid":false}
        """.trimIndent()
        val restored = Gson().fromJson(saved, PhotoBox::class.java)
        val point = restored.projectVertices()[0]

        assertEquals(0.2f, point.point.x, 0.0001f)
        assertEquals(0.6f, point.point.y, 0.0001f)
        assertEquals(0.1f, point.depth, 0.0001f)
        assertEquals(0f, restored.screenRoll, 0f)
    }

    @Test
    fun arcballKeepsUnitLengthAndUsesBothDragDirections() {
        val horizontal = BoxQuaternion.arcball(Offset.Zero, Offset(0.5f, 0f))
        val vertical = BoxQuaternion.arcball(Offset.Zero, Offset(0f, 0.5f))
        val front = BoxVector(0f, 0f, 1f)
        var orientation = BoxQuaternion.Identity
        repeat(800) { orientation = (horizontal * vertical * orientation).normalized() }

        assertEquals(0.5f, horizontal.rotate(front).x, 0.0001f)
        assertEquals(0.5f, vertical.rotate(front).y, 0.0001f)
        assertEquals(1f, orientation.rotate(front).let { it.dot(it) }, 0.0001f)
    }

    @Test
    fun sideHandleEditsOnlyWidthInTheRotatedPhotoFrame() {
        val plane = PhotoPlane(Offset(800f, 0f), 480f, Size(1f, 1.5f), 90)
        val controls = BoxControls(ProjectedBox(box), plane, density = 2f)
        val grip = controls.grips.single { it.type == BoxGripType.Width && it.sign > 0 }
        val dragged = controls.transformBox(box, grip, grip.position, grip.position + Offset(0f, 48f), plane)

        assertEquals(0.4f, dragged.dimensions.x, 0.0001f)
        assertEquals(box.dimensions.y, dragged.dimensions.y, 0.0001f)
        assertEquals(box.dimensions.z, dragged.dimensions.z, 0.0001f)
        assertEquals(grip, controls.hit(grip.position + Offset(15f, 0f)))
    }
}
