package org.tomasino.stutter.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import java.io.ByteArrayOutputStream

private const val MAX_COVER_PX = 1_000
/** More than a phone screen has, so that small print on a map can be read after zooming in. */
private const val MAX_IMAGE_PX = 2_400

/** Separators, icons and small formulas are lower or narrower than this. */
private const val MIN_IMAGE_PX = 120

/** Shrinks a cover to a JPEG no larger than needed on screen. Null when it cannot be decoded. */
fun scaleCover(bytes: ByteArray): ByteArray? = decodeScaled(bytes, MAX_COVER_PX)?.let { toJpeg(it, 85) }

/** The same for a picture inside a book. Null also when it is too small to stop for. */
fun scaleImage(bytes: ByteArray): ByteArray? = try {
    scaleForPage(bytes)
} catch (_: OutOfMemoryError) {
    // One huge picture must not cost the whole book.
    null
}

private fun scaleForPage(bytes: ByteArray): ByteArray? {
    val decoded = decodeScaled(bytes, MAX_IMAGE_PX, MIN_IMAGE_PX) ?: return null
    if (!decoded.hasAlpha()) return toJpeg(decoded, 80)
    // JPEG has no transparency, and line art is drawn for white paper.
    val onPaper = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
    Canvas(onPaper).apply {
        drawColor(Color.WHITE)
        drawBitmap(decoded, 0f, 0f, null)
    }
    decoded.recycle()
    return toJpeg(onPaper, 80)
}

private fun decodeScaled(bytes: ByteArray, maxPx: Int, minPx: Int = 1): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
    if (minOf(bounds.outWidth, bounds.outHeight) < minPx) return null

    val decodeOptions = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (longestSide / (inSampleSize * 2) >= maxPx) inSampleSize *= 2
    }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions) ?: return null
    // Sampling only halves, so up to twice the size can be left.
    val ratio = maxPx.toFloat() / maxOf(decoded.width, decoded.height)
    if (ratio >= 1f) return decoded
    val width = (decoded.width * ratio).toInt().coerceAtLeast(1)
    val height = (decoded.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(decoded, width, height, true).also { if (it !== decoded) decoded.recycle() }
}

private fun toJpeg(bitmap: Bitmap, quality: Int): ByteArray = ByteArrayOutputStream().use { output ->
    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
    bitmap.recycle()
    output.toByteArray()
}
