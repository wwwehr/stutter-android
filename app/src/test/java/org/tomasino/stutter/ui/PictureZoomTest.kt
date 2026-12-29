package org.tomasino.stutter.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PictureZoomTest {
    private val area = Size(1000f, 2000f)

    /** As wide as the area, with room above and below. */
    private val picture = Size(1000f, 800f)

    private fun PictureZoom.after(centroid: Offset = Offset.Zero, pan: Offset = Offset.Zero, zoom: Float = 1f) =
        after(centroid, pan, zoom, picture, area)

    @Test
    fun whatIsUnderTheFingersStaysThere() {
        val fingers = Offset(200f, 0f)
        val zoomed = PictureZoom().after(centroid = fingers, zoom = 3f)

        assertEquals(3f, zoomed.scale)
        // The point of the picture that was 200 from its middle is still at 200.
        assertEquals(200f, 200f * zoomed.scale + zoomed.offset.x, 0.01f)
        val further = zoomed.after(centroid = fingers, zoom = 1.5f)
        assertEquals(200f, 200f * further.scale + further.offset.x, 0.01f)
    }

    @Test
    fun movesOnlyAsFarAsThePictureReaches() {
        val zoomed = PictureZoom().after(zoom = 2f).after(pan = Offset(9_000f, 9_000f))

        // Twice as wide leaves 500 on each side. It is still lower than the area, so it stays in the middle.
        assertEquals(Offset(500f, 0f), zoomed.offset)
        assertEquals(Offset(-500f, 0f), zoomed.after(pan = Offset(-9_000f, 0f)).offset)
    }

    @Test
    fun staysBetweenFullPageAndTheLargestSize() {
        val largest = PictureZoom().after(zoom = 100f)
        assertEquals(PictureZoom.MAX_SCALE, largest.scale)

        val back = largest.after(pan = Offset(700f, 100f)).after(centroid = Offset(300f, 50f), zoom = 0.001f)
        assertEquals(1f, back.scale)
        assertEquals(0f, back.offset.getDistance(), 0.01f)
        assertFalse(back.isZoomed)
    }
}
