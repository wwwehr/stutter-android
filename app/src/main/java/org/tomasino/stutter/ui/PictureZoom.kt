package org.tomasino.stutter.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerInputScope

/** How a picture is enlarged around its middle and then moved. */
internal data class PictureZoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    val isZoomed: Boolean get() = scale > 1f

    /**
     * The same picture after a gesture. What was under the fingers stays there, unless that would
     * leave an empty gap at an edge. [centroid] is measured from the middle of [area], and
     * [picture] is the size of the picture before it is enlarged.
     */
    fun after(centroid: Offset, pan: Offset, zoom: Float, picture: Size, area: Size): PictureZoom {
        val newScale = (scale * zoom).coerceIn(1f, MAX_SCALE)
        val moved = centroid + pan - (centroid - offset) * (newScale / scale)
        val limitX = ((picture.width * newScale - area.width) / 2).coerceAtLeast(0f)
        val limitY = ((picture.height * newScale - area.height) / 2).coerceAtLeast(0f)
        return PictureZoom(
            scale = newScale,
            offset = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY)),
        )
    }

    companion object {
        const val MAX_SCALE = 6f
    }
}

/**
 * Two fingers always zoom. One finger moves the picture only while [isZoomed]. All other touches
 * are left to the gestures of the reading area, such as the tap that continues.
 */
internal suspend fun PointerInputScope.detectPictureZoom(
    isZoomed: () -> Boolean,
    onGesture: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    var isOurs = false
    var moved = Offset.Zero
    do {
        val event = awaitPointerEvent()
        val pan = event.calculatePan()
        moved += pan
        val hasTwoFingers = event.changes.count { it.pressed } > 1
        // Once it is ours it stays so, or the last finger to leave would count as a tap or a swipe.
        if (hasTwoFingers || (isZoomed() && moved.getDistance() > viewConfiguration.touchSlop)) isOurs = true
        if (isOurs) {
            val centroid = event.calculateCentroid(useCurrent = false)
            if (centroid != Offset.Unspecified) onGesture(centroid, pan, event.calculateZoom())
            event.changes.forEach { it.consume() }
        }
    } while (event.changes.any { it.pressed })
}
