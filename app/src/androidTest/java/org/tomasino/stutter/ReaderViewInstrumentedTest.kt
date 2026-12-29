package org.tomasino.stutter

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View.MeasureSpec
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.tomasino.stutter.reader.ReaderView
import org.tomasino.stutter.settings.AppearanceOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ReaderViewInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    private val appearance = AppearanceOptions.DEFAULT

    private fun onView(block: (ReaderView) -> Unit) = instrumentation.runOnMainSync {
        val view = ReaderView(instrumentation.targetContext)
        view.setAppearance(appearance)
        view.setLanguageTag("en")
        view.measure(
            MeasureSpec.makeMeasureSpec(WIDTH, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(HEIGHT, MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, WIDTH, HEIGHT)
        block(view)
    }

    private fun ReaderView.drawToBitmap() = draw(Canvas(bitmap))

    /** The middle of what is drawn in the color of the center letter. */
    private fun centerLetterX(): Float {
        val pixels = IntArray(WIDTH * HEIGHT)
        bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        val columns = pixels.indices.filter { pixels[it] == appearance.centerColor }.map { it % WIDTH }
        assertTrue("No center letter", columns.isNotEmpty())
        return (columns.min() + columns.max()) / 2f
    }

    @Test
    fun drawsWithFlankers() = onView { view ->
        view.setShowFlankers(true)
        view.setWord("hello", "world")
        view.drawToBitmap()
    }

    @Test
    fun advancingDoesNotRepeatAppearanceWorkAndTheCacheStaysBounded() = onView { view ->
        val applied = view.appearanceChanges
        val clears = view.widthCacheClears
        repeat(1_000) {
            // What the screen may repeat at every word.
            view.setAppearance(appearance.copy())
            view.setShowFlankers(false)
            view.setLanguageTag("en")
            view.setWord("word$it", null, it, it + 1L)
            view.drawToBitmap()
        }
        assertEquals(applied, view.appearanceChanges)
        assertEquals(clears, view.widthCacheClears)
        assertTrue(view.widthCacheSize <= 512)
    }

    @Test
    fun aNewFontShowsInTheNextDraw() = onView { view ->
        view.setWord("reading", null)
        view.drawToBitmap()
        val before = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        view.setAppearance(appearance.copy(fontFamilyName = "opendyslexic"))
        view.drawToBitmap()
        assertFalse(before.sameAs(bitmap))
    }

    @Test
    fun theCenterLetterStaysInPlace() = onView { view ->
        val padding = view.paddingLeft
        val content = WIDTH - 2 * padding
        val textSize = appearance.baseTextSizeSp * view.resources.displayMetrics.scaledDensity
        val cases = listOf("en" to 1f / 3, "ar" to 2f / 3)
        val words = mapOf(
            "en" to listOf("ill", "mammoth", "WWWWW", "été", "naïveté", "it"),
            "ar" to listOf("مرحبا", "كتاب", "من"),
        )
        for ((language, anchor) in cases) for (word in words.getValue(language)) {
            view.setLanguageTag(language)
            view.setWord(word, null)
            view.drawToBitmap()
            // The space around a letter is not the same on both sides.
            assertEquals(word, padding + content * anchor, centerLetterX(), textSize * 0.2f)
        }
    }

    @Test
    fun reportsEveryPresentationOfTheSameWord() {
        val reported = mutableListOf<Long>()
        ActivityScenario.launch(ReaderActivity::class.java).use { scenario ->
            lateinit var view: ReaderView
            scenario.onActivity { activity ->
                view = ReaderView(activity)
                activity.setContentView(view)
            }
            for (presentation in 1L..5L) {
                val latch = CountDownLatch(1)
                scenario.onActivity {
                    view.onWordDrawn = { drawn, _ ->
                        reported += drawn
                        latch.countDown()
                    }
                    view.setWord("very", "very", 0, presentation)
                }
                assertTrue(latch.await(2, TimeUnit.SECONDS))
            }
        }
        assertEquals((1L..5L).toList(), reported)
    }

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 600
    }
}
