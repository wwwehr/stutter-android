package org.tomasino.stutter.reader

import org.tomasino.stutter.tokenizer.Still
import org.tomasino.stutter.tokenizer.imageParagraph
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tomasino.stutter.hyphenation.PatternHyphenator
import org.tomasino.stutter.library.ChapterInfo
import org.tomasino.stutter.library.ReadingPosition
import org.tomasino.stutter.scheduler.FakeFrameClock
import org.tomasino.stutter.scheduler.SchedulerImpl
import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.tokenizer.IcuTokenizer
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingSessionTest {
    private val saved = mutableListOf<Pair<ReadingPosition, Float>>()
    private var readErrors = 0

    private val options = SessionOptions(
        // One word per second and no other delays.
        playback = PlaybackOptions(60, 1, 1f, 1f, 1f, 1f, 1f, 1f, 2),
        maxWordLength = 50,
        languageTag = "en",
        autoContinueChapters = true,
    )

    private fun TestScope.session(isDrawn: Boolean = true) = ReadingSession(
        scope = backgroundScope,
        scheduler = SchedulerImpl(backgroundScope, FakeFrameClock(testScheduler)),
        tokenizer = IcuTokenizer(),
        hyphenator = PatternHyphenator(),
        tokenizeDispatcher = StandardTestDispatcher(testScheduler),
        onPosition = { _, position, progress -> saved += position to progress },
        onReadError = { readErrors++ },
    ).also { session ->
        if (isDrawn) backgroundScope.launch { session.drawEveryWord(testScheduler) }
    }

    private fun document(vararg chapters: String) = OpenDocument(
        title = null,
        author = null,
        languageTag = null,
        chapters = chapters.map { ChapterInfo(null, it.length) },
        readChapter = { chapters[it] },
    )

    private val ReadingSession.word get() = state.value.run { tokens.getOrNull(tokenIndex)?.text }

    @Test
    fun opensPausedAtTheSavedPosition() = runTest {
        val session = session()
        session.open(document("a b", "c d e"), ReadingPosition(1, 2), options)
        runCurrent()

        assertEquals("e", session.word)
        assertFalse(session.state.value.isPlaying)
        advanceTimeBy(5_000)
        assertEquals("e", session.word)
    }

    @Test
    fun resumingContinuesWithTheNextWord() = runTest {
        val session = session()
        session.open(document("a b c d"), ReadingPosition(0, 1), options)
        runCurrent()
        session.togglePlay()
        advanceTimeBy(1_001)

        assertEquals("c", session.word)
    }

    @Test
    fun continuesIntoTheNextChapterAfterHoldingTheLastWord() = runTest {
        val session = session()
        session.open(document("a b", "c d"), ReadingPosition(), options)
        runCurrent()
        session.togglePlay()
        advanceTimeBy(1_001)
        assertEquals("b", session.word)

        advanceTimeBy(900)
        assertEquals("b", session.word)
        assertTrue(session.state.value.isPlaying)

        advanceTimeBy(200)
        assertEquals("c", session.word)
        assertTrue(session.state.value.isPlaying)

        advanceTimeBy(1_000)
        assertEquals("d", session.word)
        advanceTimeBy(5_000)
        assertFalse(session.state.value.isPlaying)
        assertEquals(1f, session.state.value.progress)
    }

    @Test
    fun waitsAtTheNextChapterWhenAutoContinueIsOff() = runTest {
        val session = session()
        session.open(document("a b", "c d"), ReadingPosition(), options.copy(autoContinueChapters = false))
        runCurrent()
        session.togglePlay()
        advanceTimeBy(10_000)

        assertEquals("c", session.word)
        assertFalse(session.state.value.isPlaying)

        session.togglePlay()
        advanceTimeBy(1_001)
        assertEquals("d", session.word)
    }

    @Test
    fun pausingDuringTheHoldStopsBeforeTheNextChapterPlays() = runTest {
        val session = session()
        session.open(document("a b", "c d"), ReadingPosition(), options)
        runCurrent()
        session.togglePlay()
        advanceTimeBy(1_500)
        session.togglePlay()
        advanceTimeBy(10_000)

        assertEquals("c", session.word)
        assertFalse(session.state.value.isPlaying)
    }

    @Test
    fun seekingBackDuringTheHoldStaysInTheChapter() = runTest {
        val session = session()
        session.open(document("a b", "c d"), ReadingPosition(), options)
        runCurrent()
        session.togglePlay()
        advanceTimeBy(1_500)
        session.seekToToken(0)
        advanceTimeBy(10_000)

        assertEquals("a", session.word)
        assertEquals(0, session.state.value.chapterIndex)
    }

    @Test
    fun changingMaxWordLengthKeepsTheWord() = runTest {
        val session = session()
        session.open(document("Some extraordinarily complicated sentence"), ReadingPosition(0, 3), options)
        runCurrent()
        assertEquals("sentence", session.word)

        session.configure(options.copy(maxWordLength = 5))
        runCurrent()

        assertTrue("sentence".startsWith(session.word!!.trimEnd('-')))
        assertEquals(ReadingPosition(0, 3), session.currentPosition())
    }

    @Test
    fun jumpingLoadsTheTargetChapterPaused() = runTest {
        val session = session()
        session.open(document("a b c", "d e"), ReadingPosition(), options)
        runCurrent()
        session.togglePlay()
        advanceTimeBy(500)
        session.jumpTo(ReadingPosition(1, 1))
        advanceTimeBy(5_000)
        assertEquals("e", session.word)
        assertFalse(session.state.value.isPlaying)

        session.jumpTo(ReadingPosition(1, 0))
        runCurrent()
        assertEquals("d", session.word)
    }

    @Test
    fun nextAndPreviousChapterKeepThePlayState() = runTest {
        val session = session()
        session.open(document("a b", "c d", "e f"), ReadingPosition(), options)
        runCurrent()
        session.previousChapter()
        runCurrent()
        assertEquals("a", session.word)

        session.nextChapter()
        session.nextChapter()
        session.nextChapter()
        runCurrent()
        assertEquals("e", session.word)
        assertFalse(session.state.value.isPlaying)

        session.togglePlay()
        runCurrent()
        session.previousChapter()
        advanceTimeBy(1_001)
        assertEquals("d", session.word)
        assertTrue(session.state.value.isPlaying)
    }

    @Test
    fun savesOnPauseAndPeriodicallyAndAfterSeeking() = runTest {
        val session = session()
        session.open(document(List(100) { "w$it" }.joinToString(" ")), ReadingPosition(), options)
        runCurrent()
        session.togglePlay()
        advanceTimeBy(10_500)
        // The periodic save and the tenth word fall on the same instant, in either order.
        assertTrue(saved.last().first.wordIndex in 9..10)

        advanceTimeBy(2_000)
        session.togglePlay()
        runCurrent()
        assertEquals(12, saved.last().first.wordIndex)

        session.seekToToken(50)
        session.seekToToken(60)
        val before = saved.size
        advanceTimeBy(501)
        assertEquals(before + 1, saved.size)
        assertEquals(60, saved.last().first.wordIndex)
    }

    @Test
    fun switchingDocumentsStoresThePositionOfTheFirst() = runTest {
        val session = session()
        session.open(document("a b c"), ReadingPosition(0, 1), options)
        runCurrent()
        session.seekToToken(2)
        runCurrent()
        session.open(document("x y"), ReadingPosition(), options)

        assertEquals(ReadingPosition(0, 2), saved.last().first)
    }

    @Test
    fun unreadableChapterIsReported() = runTest {
        val session = session()
        val broken = OpenDocument(null, null, null, listOf(ChapterInfo(null, 5))) { throw IOException() }
        session.open(broken, ReadingPosition(), options)
        runCurrent()

        assertEquals(1, readErrors)
        assertFalse(session.state.value.isLoading)
    }

    @Test
    fun progressCoversTheWholeDocument() {
        val chapters = listOf(ChapterInfo(null, 100), ChapterInfo(null, 300))
        assertEquals(0f, documentProgress(chapters, 0, 0, 11))
        assertEquals(0.125f, documentProgress(chapters, 0, 5, 11))
        assertEquals(0.25f, documentProgress(chapters, 1, 0, 11))
        assertEquals(1f, documentProgress(chapters, 1, 10, 11))
        assertEquals(0f, documentProgress(emptyList(), 0, 0, 0))
    }

    private val counting = options.copy(countWords = true)

    private fun ReadingSession.laterMs(playback: PlaybackOptions = options.playback) = state.value.run {
        laterChaptersMs(chapterTimings, chapterIndex, document!!.chapters.size, playback)
    }

    @Test
    fun countsAllChaptersInTheBackground() = runTest {
        val session = session()
        session.open(document("a b", "c d e", "f"), ReadingPosition(1), counting)
        assertEquals(null, session.laterMs())
        runCurrent()

        assertEquals(setOf(0, 1, 2), session.state.value.chapterTimings.keys)
        assertEquals(1_000L, session.laterMs())
        session.previousChapter()
        runCurrent()
        assertEquals(4_000L, session.laterMs())
    }

    @Test
    fun changingTheSpeedDoesNotReadTheBookAgain() = runTest {
        var reads = 0
        val document = OpenDocument(null, null, null, List(3) { ChapterInfo(null, 3) }) { reads++; "a b" }
        val session = session()
        session.open(document, ReadingPosition(), counting)
        runCurrent()
        val before = reads
        val faster = options.playback.copy(wpm = 120)
        session.configure(counting.copy(playback = faster))
        runCurrent()

        assertEquals(before, reads)
        assertEquals(4_000L, session.laterMs())
        assertEquals(2_000L, session.laterMs(faster))
    }

    @Test
    fun countsAgainWhenWordsAreSplitDifferently() = runTest {
        val session = session()
        session.open(document("a", "extraordinary-circumstances"), ReadingPosition(), counting.copy(maxWordLength = 50))
        runCurrent()
        val before = session.laterMs()!!
        session.configure(counting.copy(maxWordLength = 5))
        runCurrent()

        assertTrue(session.laterMs()!! > before)
    }

    @Test
    fun openingAnotherDocumentDropsTheCounts() = runTest {
        val session = session()
        session.open(document("a", "b c d"), ReadingPosition(), counting)
        runCurrent()
        session.open(document("a", "b"), ReadingPosition(), counting)
        assertTrue(session.state.value.chapterTimings.isEmpty())
        runCurrent()

        assertEquals(1_000L, session.laterMs())
    }

    @Test
    fun countsOnlyWhileTheSettingIsOn() = runTest {
        val session = session()
        session.open(document("a", "b"), ReadingPosition(), options)
        runCurrent()
        assertTrue(session.state.value.chapterTimings.isEmpty())
        session.configure(counting)
        runCurrent()
        assertEquals(1_000L, session.laterMs())
        session.configure(options)
        assertTrue(session.state.value.chapterTimings.isEmpty())
    }

    @Test
    fun countingSkipsUnreadableChaptersSilently() = runTest {
        val document = OpenDocument(null, null, null, List(3) { ChapterInfo(null, 1) }) {
            if (it == 1) throw IOException() else "a"
        }
        val session = session()
        session.open(document, ReadingPosition(), counting)
        runCurrent()

        assertEquals(1_000L, session.laterMs())
        assertEquals(0, readErrors)
    }

    @Test
    fun holdsTheLastWordFromTheMomentItIsDrawn() = runTest {
        val session = session(isDrawn = false)
        session.open(document("a b", "c d"), ReadingPosition(), options)
        runCurrent()
        val draw = { session.onDrawn(session.state.value.presentation, testScheduler.currentTime * 1_000_000L) }
        draw()
        session.togglePlay()
        advanceTimeBy(5_000)
        assertEquals("b", session.word)
        assertTrue(session.state.value.isPlaying)

        draw()
        advanceTimeBy(999)
        assertEquals("b", session.word)
        advanceTimeBy(10)
        assertEquals("c", session.word)
    }

    /** Counts how often each chapter is read. A chapter in [gates] waits for its gate. */
    private class Book(vararg val chapters: String, val gates: Map<Int, CompletableDeferred<Unit>> = emptyMap()) {
        val reads = mutableListOf<Int>()
        val document = OpenDocument(null, null, null, chapters.map { ChapterInfo(null, it.length) }) {
            reads += it
            gates[it]?.await()
            chapters[it]
        }
    }

    @Test
    fun countingAndReadingShareTheWork() = runTest {
        val book = Book("a b", "c d e", "f", "g h")
        val session = session()
        session.open(book.document, ReadingPosition(), counting)
        runCurrent()

        assertEquals(listOf(0, 1, 2, 3), book.reads.sorted())
        assertEquals((0..3).toSet(), session.state.value.chapterTimings.keys)
    }

    @Test
    fun aRequestedChapterGoesBeforeCountingWhichThenFinishes() = runTest {
        val gate = CompletableDeferred<Unit>()
        val book = Book("a", "b", "c", "d", "e f", gates = mapOf(2 to gate))
        val session = session()
        session.open(book.document, ReadingPosition(), counting)
        runCurrent()
        assertEquals(listOf(0, 1, 2), book.reads)

        session.jumpTo(ReadingPosition(4))
        runCurrent()
        assertEquals("e", session.word)
        assertEquals(4, book.reads[3])

        gate.complete(Unit)
        runCurrent()
        assertEquals((0..4).toSet(), session.state.value.chapterTimings.keys)
    }

    @Test
    fun aChapterBeingCountedIsNotReadAgainWhenRequested() = runTest {
        val gate = CompletableDeferred<Unit>()
        val book = Book("a", "b", "c d", gates = mapOf(2 to gate))
        val session = session()
        session.open(book.document, ReadingPosition(), counting)
        runCurrent()
        session.jumpTo(ReadingPosition(2))
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertEquals("c", session.word)
        assertEquals(1, book.reads.count { it == 2 })
    }

    @Test
    fun switchingBooksWhileCountingPublishesNothingOld() = runTest {
        val gate = CompletableDeferred<Unit>()
        val old = Book("a", "b", "c c c c", gates = mapOf(2 to gate))
        val session = session()
        session.open(old.document, ReadingPosition(), counting)
        runCurrent()
        session.open(document("x", "y y"), ReadingPosition(), counting)
        gate.complete(Unit)
        runCurrent()

        assertEquals(setOf(0, 1), session.state.value.chapterTimings.keys)
        assertEquals(2_000L, session.laterMs())
    }

    @Test
    fun switchingTheLanguageWhileCountingStartsOver() = runTest {
        val gate = CompletableDeferred<Unit>()
        val book = Book("a", "b", "c", gates = mapOf(2 to gate))
        val session = session()
        session.open(book.document, ReadingPosition(), counting)
        runCurrent()
        assertTrue(session.state.value.chapterTimings.isNotEmpty())
        session.configure(counting.copy(languageTag = "de"))
        assertTrue(session.state.value.chapterTimings.isEmpty())
        gate.complete(Unit)
        runCurrent()

        assertEquals(setOf(0, 1, 2), session.state.value.chapterTimings.keys)
        assertEquals(2, book.reads.count { it == 1 })
    }

    @Test
    fun withoutTimeLeftOnlyTheNextChapterIsPrepared() = runTest {
        val book = Book("a", "b", "c", "d")
        val session = session()
        session.open(book.document, ReadingPosition(), options)
        runCurrent()
        assertEquals(listOf(0, 1), book.reads)

        session.nextChapter()
        runCurrent()
        assertEquals("b", session.word)
        assertEquals(listOf(0, 1, 2), book.reads)
    }

    @Test
    fun turningTimeLeftOffStopsCounting() = runTest {
        val gate = CompletableDeferred<Unit>()
        val book = Book("a", "b", "c", "d", gates = mapOf(2 to gate))
        val session = session()
        session.open(book.document, ReadingPosition(), counting)
        runCurrent()
        session.configure(options)
        gate.complete(Unit)
        runCurrent()

        assertEquals(listOf(0, 1, 2), book.reads)
        assertTrue(session.state.value.chapterTimings.isEmpty())
    }

    @Test
    fun aChapterThatStartsWithAPictureWaitsThere() = runTest {
        val session = session()
        session.open(document("a b", imageParagraph(0) + "\n\nc d"), ReadingPosition(), options)
        runCurrent()
        session.togglePlay()
        advanceTimeBy(30_000)

        assertEquals(1, session.state.value.chapterIndex)
        assertEquals(Still.Picture(0), session.state.value.run { tokens[tokenIndex].still })
        assertFalse(session.state.value.isPlaying)

        session.togglePlay()
        advanceTimeBy(500)
        assertEquals("c", session.word)
        assertTrue(session.state.value.isPlaying)
    }

    @Test
    fun goingBackASentenceKeepsPlaying() = runTest {
        val session = session()
        session.open(document("a b c. D e f"), ReadingPosition(), options)
        runCurrent()
        session.togglePlay()
        advanceTimeBy(4_100)
        assertEquals("e", session.word)

        session.previousSentence()
        runCurrent()
        assertEquals("a", session.word)
        assertTrue(session.state.value.isPlaying)
        session.nextSentence()
        runCurrent()
        assertEquals("D", session.word)
    }
}

/** Stands in for the reader view. */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun ReadingSession.drawEveryWord(time: TestCoroutineScheduler) {
    state.collect { onDrawn(it.presentation, time.currentTime * 1_000_000L) }
}
