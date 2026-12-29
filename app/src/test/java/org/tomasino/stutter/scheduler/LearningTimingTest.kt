package org.tomasino.stutter.scheduler

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tomasino.stutter.hyphenation.PatternHyphenator
import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.settings.ReadingMode
import org.tomasino.stutter.tokenizer.IcuTokenizer
import org.tomasino.stutter.tokenizer.buildTokensForText
import org.tomasino.stutter.tokenizer.codeParagraph

@OptIn(ExperimentalCoroutinesApi::class)
class LearningTimingTest {
    private val learning = PlaybackOptions.DEFAULT.copy(mode = ReadingMode.Learning, wpm = 200)

    private fun tokens(text: String) = buildTokensForText(text, "en", 13, IcuTokenizer(), PatternHyphenator())

    @Test
    fun restsHalfASecondAfterASentence() {
        val (last, plain) = tokens("it stays. And then it goes on").let { it[1] to it[3] }
        val restMs = (wordDelayNanos(last, learning, 1) - wordDelayNanos(plain, learning, 3)) / NANOS_PER_MS
        assertEquals(500.0, restMs.toDouble(), 30.0)
    }

    @Test
    fun aWordGetsItsWholeTimeAgainAfterAPause() = runTest {
        val clock = FakeFrameClock(testScheduler)
        val scheduler = SchedulerImpl(backgroundScope, clock)
        val screen = FakeScreen(backgroundScope, testScheduler, scheduler, clock)
        scheduler.load(tokens("one two three"), learning)
        scheduler.play()
        advanceTimeBy(200)
        scheduler.pause()
        advanceTimeBy(5_000)

        scheduler.resume()
        advanceTimeBy(200)
        assertEquals(0, screen.latest?.index)
        advanceTimeBy(100)
        assertEquals(1, screen.latest?.index)
    }

    @Test
    fun codeWaitsUntilResumed() = runTest {
        val clock = FakeFrameClock(testScheduler)
        val scheduler = SchedulerImpl(backgroundScope, clock)
        val screen = FakeScreen(backgroundScope, testScheduler, scheduler, clock)
        scheduler.load(tokens("one\n\n" + codeParagraph("a = 1\nb = 2") + "\n\ntwo"), learning)
        scheduler.play()
        advanceTimeBy(60_000)
        assertEquals(1, screen.latest?.index)
        assertEquals(SchedulerState.Paused, scheduler.state.value)

        scheduler.resume()
        advanceTimeBy(10_000)
        assertEquals(SchedulerState.Finished, scheduler.state.value)
    }
}
