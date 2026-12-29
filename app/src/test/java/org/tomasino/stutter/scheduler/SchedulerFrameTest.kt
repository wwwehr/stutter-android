package org.tomasino.stutter.scheduler

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.tokenizer.Token
import kotlin.math.abs

/** Playback on a screen that shows frames, may be late, and has to draw a word before the next. */
@OptIn(ExperimentalCoroutinesApi::class)
class SchedulerFrameTest {
    private val hz60 = 1_000_000_000L / 60
    private val hz90 = 1_000_000_000L / 90

    private val uniform = PlaybackOptions(500, 1, 1f, 1f, 1f, 1f, 1f, 1f, 2)

    private class Playback(val scheduler: SchedulerImpl, val clock: FakeFrameClock, val screen: FakeScreen) {
        val indices get() = screen.drawn.map { it.index }
        fun ms(index: Int) = screen.drawn.first { it.index == index }.ms
    }

    private fun TestScope.playback(
        tokens: List<Token>,
        period: Long,
        options: PlaybackOptions = uniform,
        drawMs: Long = 3,
    ): Playback {
        val clock = FakeFrameClock(testScheduler, period)
        val scheduler = SchedulerImpl(backgroundScope, clock)
        val screen = FakeScreen(backgroundScope, testScheduler, scheduler, clock, drawMs)
        runCurrent()
        scheduler.load(tokens, options)
        return Playback(scheduler, clock, screen)
    }

    private fun words(count: Int) = List(count) { token("w$it") }

    private fun token(text: String, isSentenceEnd: Boolean = false) =
        Token(text, isSentenceEnd, false, false, false, false, wordIndex = 0)

    @Test
    fun keepsPaceAndDeadlinesAtEverySpeed() {
        for (period in listOf(hz60, hz90)) for (wpm in listOf(450, 500, 600, 625)) runTest {
            val playback = playback(words(1_000), period, uniform.copy(wpm = wpm))
            playback.scheduler.play()
            advanceTimeBy(200_000)

            assertEquals((0..999).toList(), playback.indices)
            assertEquals(SchedulerState.Finished, playback.scheduler.state.value)
            val span = playback.ms(999) - playback.ms(0)
            assertEquals(wpm.toDouble(), 999 * 60_000.0 / span, wpm * 0.01)
            val drawn = playback.screen.drawn
            val first = drawn.first()
            val errors = drawn.map {
                abs((it.ms - first.ms) * NANOS_PER_MS - (it.deadlineNanos - first.deadlineNanos))
            }
            // Half a period of rounding to a frame, and the whole milliseconds of virtual time.
            assertTrue("$wpm: ${errors.max()}", errors.max() <= period / 2 + 2 * NANOS_PER_MS)
            // No rebase: the last deadline is where uniform timing puts it.
            val planned = 999 * (60_000_000_000.0 / wpm)
            assertEquals(planned, (drawn.last().deadlineNanos - first.deadlineNanos).toDouble(), 1_000.0)
        }
    }

    @Test
    fun mixesTenAndElevenFramesAt500WpmAnd90Hz() = runTest {
        val playback = playback(words(200), hz90)
        playback.scheduler.play()
        advanceTimeBy(30_000)

        val frames = playback.screen.drawn.zipWithNext { a, b -> Math.round((b.ms - a.ms) * 1e6 / hz90).toInt() }
        assertEquals(setOf(10, 11), frames.toSet())
        assertEquals(10.8, frames.average(), 0.05)
    }

    /** A Pixel 7 at 90 Hz draws up to 12 ms after the frame time, on top of rounding to a frame. */
    @Test
    fun slowDrawsAreNotMistakenForStalls() = runTest {
        val playback = playback(words(500), hz90, drawMs = 12)
        playback.scheduler.play()
        advanceTimeBy(90_000)

        val drawn = playback.screen.drawn
        assertEquals((0..499).toList(), playback.indices)
        val latest = drawn.maxOf { it.ms * NANOS_PER_MS - it.deadlineNanos }
        assertTrue("$latest", latest > hz90 * 3 / 2)
        assertEquals(499 * 120e6, (drawn.last().deadlineNanos - drawn.first().deadlineNanos).toDouble(), 1_000.0)
    }

    @Test
    fun wordsAfterAStallKeepTheirTimeAndNoneIsLost() {
        for (period in listOf(hz60, hz90)) for (stallMs in listOf(150, 250, 500)) runTest {
            val playback = playback(words(8), period)
            playback.clock.blocked = 100L until 100L + stallMs
            playback.scheduler.play()
            advanceTimeBy(5_000)

            assertEquals((0..7).toList(), playback.indices)
            assertTrue(playback.ms(1) >= 100 + stallMs)
            for (index in 1..6) {
                val dwell = (playback.ms(index + 1) - playback.ms(index)) * NANOS_PER_MS
                assertTrue("$stallMs: $index took $dwell", dwell >= 120 * NANOS_PER_MS - 2 * period)
            }
            val afterStall = (playback.ms(2) - playback.ms(1)) * NANOS_PER_MS
            assertTrue(afterStall >= 120 * NANOS_PER_MS - period)
            assertTrue(afterStall <= 120 * NANOS_PER_MS + 2 * period)
        }
    }

    @Test
    fun punctuationKeepsItsDelayAfterAStall() = runTest {
        val tokens = listOf(token("a"), token("b.", isSentenceEnd = true), token("c"), token("d"))
        val playback = playback(tokens, hz90, uniform.copy(sentenceDelay = 2.5f))
        playback.clock.blocked = 100L until 350L
        playback.scheduler.play()
        advanceTimeBy(5_000)

        assertEquals(listOf(0, 1, 2, 3), playback.indices)
        assertTrue(playback.ms(2) - playback.ms(1) >= 300 - 12)
    }

    @Test
    fun repeatedWordsAreShownOneByOne() = runTest {
        val playback = playback(List(6) { token("very") }, hz90)
        playback.clock.blocked = 100L until 600L
        playback.scheduler.play()
        advanceTimeBy(5_000)

        assertEquals((0..5).toList(), playback.indices)
        assertTrue(playback.screen.drawn.zipWithNext { a, b -> b.ms - a.ms }.all { it >= 97 })
    }

    @Test
    fun seekDuringAStallContinuesFromTheTarget() = runTest {
        val playback = playback(words(10), hz90)
        playback.clock.blocked = 100L until 350L
        playback.scheduler.play()
        advanceTimeBy(200)
        playback.scheduler.seekTo(6)
        advanceTimeBy(5_000)

        assertEquals(listOf(0, 6, 7, 8, 9), playback.indices)
        assertTrue(playback.ms(6) >= 350)
        assertTrue(playback.ms(7) - playback.ms(6) >= 108)
    }

    @Test
    fun drawingWithinTheFrameDoesNotSlowThePace() = runTest {
        // Most of a frame passes before each word is drawn.
        val playback = playback(words(1_000), hz90, drawMs = 10)
        playback.scheduler.play()
        advanceTimeBy(200_000)

        assertEquals(999 * 120.0, (playback.ms(999) - playback.ms(0)).toDouble(), 12.0)
    }

    @Test
    fun changingTheRefreshRateNeitherSkipsNorRepeats() = runTest {
        val playback = playback(words(100), hz90)
        playback.scheduler.play()
        advanceTimeBy(5_000)
        playback.clock.refreshPeriodNanos = hz60
        advanceTimeBy(10_000)

        assertEquals((0..99).toList(), playback.indices)
        assertEquals(99 * 120.0, (playback.ms(99) - playback.ms(0)).toDouble(), 20.0)
    }

    @Test
    fun waitsForADetachedScreen() = runTest {
        val playback = playback(words(5), hz90)
        playback.scheduler.play()
        advanceTimeBy(60)
        playback.screen.isAttached = false
        advanceTimeBy(5_000)
        assertEquals(listOf(0), playback.indices)
        assertEquals(1, playback.screen.latest?.index)

        playback.screen.isAttached = true
        advanceTimeBy(5_000)
        assertEquals((0..4).toList(), playback.indices)
        assertTrue(playback.ms(2) - playback.ms(1) >= 108)
    }

    @Test
    fun finishesOnlyAfterTheLastWordWasDrawn() = runTest {
        val playback = playback(words(2), hz90)
        playback.clock.blocked = 100L until 900L
        playback.scheduler.play()
        advanceTimeBy(899)
        assertEquals(SchedulerState.Playing, playback.scheduler.state.value)
        advanceTimeBy(100)
        assertEquals(SchedulerState.Finished, playback.scheduler.state.value)
        assertTrue(playback.ms(1) >= 900)
    }

    @Test
    fun pausingKeepsTheTimeTheWordHasLeft() = runTest {
        val playback = playback(words(3), hz90)
        playback.scheduler.play()
        advanceTimeBy(60)
        playback.scheduler.pause()
        advanceTimeBy(3_000)
        assertEquals(listOf(0), playback.indices)

        playback.scheduler.resume()
        advanceTimeBy(1_000)
        assertEquals(listOf(0, 1, 2), playback.indices)
        assertEquals(3_120.0, playback.ms(1).toDouble(), 12.0)
    }

    @Test
    fun changingTheSpeedKeepsTheWordAndUsesTheNewTime() = runTest {
        val playback = playback(words(4), hz90)
        playback.scheduler.play()
        advanceTimeBy(60)
        playback.scheduler.updateOptions(uniform.copy(wpm = 100))
        advanceTimeBy(5_000)

        assertEquals(listOf(0, 1, 2, 3), playback.indices)
        assertEquals(600.0, (playback.ms(1) - playback.ms(0)).toDouble(), 12.0)
    }

    @Test
    fun asksForNoFramesWhileAWordStaysOrPlaybackRests() = runTest {
        val playback = playback(words(50), hz90)
        playback.scheduler.play()
        advanceTimeBy(3_000)
        val shown = playback.screen.drawn.size
        assertTrue("${playback.clock.frameRequests} for $shown", playback.clock.frameRequests <= shown * 3)

        playback.scheduler.pause()
        val before = playback.clock.frameRequests
        advanceTimeBy(10_000)
        assertEquals(before, playback.clock.frameRequests)
    }

    @Test
    fun ignoresReportsAboutEarlierWords() = runTest {
        val playback = playback(words(5), hz90)
        playback.scheduler.play()
        advanceTimeBy(60)
        playback.screen.isAttached = false
        val old = playback.screen.latest!!.presentation
        advanceTimeBy(200)
        playback.scheduler.onDrawn(old, playback.clock.nowNanos())
        advanceTimeBy(2_000)

        assertEquals(1, playback.screen.latest?.index)
    }
}
