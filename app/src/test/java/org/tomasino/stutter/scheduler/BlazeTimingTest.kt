package org.tomasino.stutter.scheduler

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tomasino.stutter.hyphenation.PatternHyphenator
import org.tomasino.stutter.reader.ChapterTiming
import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.settings.ReadingMode
import org.tomasino.stutter.tokenizer.IcuTokenizer
import org.tomasino.stutter.tokenizer.buildTokensForText
import org.tomasino.stutter.tokenizer.imageParagraph

@OptIn(ExperimentalCoroutinesApi::class)
class BlazeTimingTest {
    private val blaze = PlaybackOptions.DEFAULT.copy(mode = ReadingMode.Blaze, wpm = 400)

    /** From The Adventures of Sherlock Holmes: narration, dialogue, names and long sentences. */
    private val novel = """
        To Sherlock Holmes she is always the woman. I have seldom heard him mention her under any other name. In his eyes she eclipses and predominates the whole of her sex. It was not that he felt any emotion akin to love for Irene Adler. All emotions, and that one particularly, were abhorrent to his cold, precise but admirably balanced mind.

        “Wedlock suits you,” he remarked. “I think, Watson, that you have put on seven and a half pounds since I saw you.”

        “Seven!” I answered.

        “Indeed, I should have thought a little more. Just a trifle more, I fancy, Watson. And in practice again, I observe. You did not tell me that you intended to go into harness.”

        “Then, how do you know?”
    """.trimIndent()

    private fun tokens(text: String) = buildTokensForText(text, "en", 13, IcuTokenizer(), PatternHyphenator())

    @Test
    fun speedIncludesThePauses() {
        val tokens = tokens(novel)
        val words = tokens.last().wordIndex + 1
        for (wpm in listOf(250, 400, 800)) {
            val minutes = ChapterTiming(tokens).durationMs(blaze.copy(wpm = wpm)) / 60_000.0
            assertEquals(1.0, words / minutes / wpm, 0.1)
        }
    }

    @Test
    fun shortWordsAreNotSlowerThanOthers() {
        val (the, nothing) = tokens("the nothing").map { wordDelayNanos(it.copy(isParagraphEnd = false), blaze, 0) }
        assertEquals(nothing, the)
    }

    @Test
    fun timeLeftMatchesPlayback() {
        val tokens = tokens(imageParagraph(0) + "\n\n" + novel)
        val exact = tokens.withIndex().sumOf { (index, token) -> wordDelayNanos(token, blaze, index) } / NANOS_PER_MS
        assertEquals(exact, ChapterTiming(tokens).durationMs(blaze))
    }

    @Test
    fun picturesWaitUntilResumed() = runTest {
        val clock = FakeFrameClock(testScheduler)
        val scheduler = SchedulerImpl(backgroundScope, clock)
        val screen = FakeScreen(backgroundScope, testScheduler, scheduler, clock)
        val text = listOf("One two", imageParagraph(0), "three", imageParagraph(1)).joinToString("\n\n")
        scheduler.load(tokens(text), blaze)
        scheduler.play()
        advanceTimeBy(60_000)
        assertEquals(2, screen.latest?.index)
        assertEquals(SchedulerState.Paused, scheduler.state.value)

        scheduler.resume()
        advanceTimeBy(350)
        assertEquals(2, screen.latest?.index)
        advanceTimeBy(60_000)
        assertEquals(4, screen.latest?.index)
        assertEquals(SchedulerState.Paused, scheduler.state.value)

        scheduler.resume()
        advanceTimeBy(1_000)
        assertEquals(SchedulerState.Finished, scheduler.state.value)

        // Also when a skip lands on one.
        scheduler.play()
        advanceTimeBy(50)
        scheduler.seekTo(2)
        assertEquals(SchedulerState.Paused, scheduler.state.value)
        assertTrue(screen.drawn.isNotEmpty())
    }
}
