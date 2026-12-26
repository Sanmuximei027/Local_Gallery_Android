package com.example.localgallery

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoAnalysisBoundsTest {
    private val viewport = Size(800f, 1200f)
    private val landscapePhoto = Size(1600f, 800f)

    @Test
    fun marksUseTheFittedPhotoBounds() {
        val bounds = photoAnalysisBounds(viewport, landscapePhoto, 1f, Offset.Zero)

        assertEquals(Rect(0f, 400f, 800f, 800f), bounds)
    }

    @Test
    fun marksFollowZoomAroundTheViewportCenterAndPan() {
        val bounds = photoAnalysisBounds(viewport, landscapePhoto, 2f, Offset(100f, -40f))

        assertEquals(Rect(-300f, 160f, 1300f, 960f), bounds)
    }

    @Test
    fun drawingWaitsForThePhotoSize() {
        assertNull(photoAnalysisBounds(viewport, Size.Unspecified, 1f, Offset.Zero))
    }

    @Test
    fun rotatedPhotoFitsAndScreenCoordinatesRoundTrip() {
        val portrait = Size(400f, 800f)
        assertEquals(Rect(0f, 400f, 800f, 800f), photoAnalysisBounds(viewport, portrait, 1f, Offset.Zero, 90))
        val plane = checkNotNull(photoPlane(viewport, portrait, 2f, Offset(40f, -60f), 270))
        val photoPoint = Offset(0.25f, 1.5f)

        assertEquals(photoPoint, plane.toPhoto(plane.toScreen(photoPoint)))
    }
}
