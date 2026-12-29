package org.tomasino.stutter.scheduler

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.tomasino.stutter.perf.PlaybackTrace
import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.settings.ReadingMode
import org.tomasino.stutter.tokenizer.Token
import kotlin.math.max

/**
 * Word deadlines lie on a timeline that only the clock drives. A word that is due is shown on the
 * frame nearest its deadline, and never before the previous word was drawn. After a stall the
 * timeline moves back, so that no word is skipped or cut short to catch up.
 *
 * Playback pauses at every still, until [resume].
 *
 * Must be used from a single thread, which [scope] runs on.
 */
class SchedulerImpl(
    private val scope: CoroutineScope,
    private val clock: FrameClock,
) : Scheduler {
    private val mutableState = MutableStateFlow<SchedulerState>(SchedulerState.Idle)
    private val mutableEvents = MutableSharedFlow<ScheduledToken>(extraBufferCapacity = 64)

    override val state: StateFlow<SchedulerState> = mutableState.asStateFlow()
    override val events: Flow<ScheduledToken> = mutableEvents.asSharedFlow()

    private var tokens: List<Token> = emptyList()
    private var options: PlaybackOptions = PlaybackOptions.DEFAULT

    /** When each word starts, counted from the first one. Has one more entry for the end. */
    private var offsets = LongArray(1)
    private var job: Job? = null

    /** The word on screen, or -1 before the first one. */
    private var shownIndex = -1

    /** Identifies the last time a word was shown. The same word can be shown again. */
    private var presentation = 0L

    /** Completed with the time at which the word on screen was drawn. */
    private var drawn = CompletableDeferred<Long>()

    /** The time at which the first word would have started. */
    private var origin = 0L

    /** After a stall, the next word must not appear before this. */
    private var earliestNext = Long.MIN_VALUE

    /** How much of its time the word on screen has had. Valid while not playing. */
    private var elapsed = 0L

    override fun load(tokens: List<Token>, options: PlaybackOptions) {
        stop()
        this.tokens = tokens
        this.options = options
        offsets = computeOffsets(tokens, options)
        shownIndex = -1
        elapsed = 0L
        mutableState.value = SchedulerState.Idle
    }

    /** The word on screen keeps the time it has had, and the rest follows the new options. */
    override fun updateOptions(options: PlaybackOptions) {
        val isPlaying = state.value == SchedulerState.Playing
        if (isPlaying) elapsed = elapsedNow()
        this.options = options
        offsets = computeOffsets(tokens, options)
        if (isPlaying) start()
    }

    override fun play() {
        if (tokens.isEmpty()) return
        when (state.value) {
            SchedulerState.Playing -> return
            SchedulerState.Finished -> {
                shownIndex = -1
                elapsed = 0L
            }
            else -> Unit
        }
        start()
    }

    override fun pause() {
        if (state.value != SchedulerState.Playing) return
        elapsed = elapsedNow()
        stop()
        PlaybackTrace.paused()
        mutableState.value = SchedulerState.Paused
    }

    override fun resume() {
        if (state.value != SchedulerState.Paused) return
        // The reader was looking at the paragraph, so the word gets its whole time again.
        if (options.mode == ReadingMode.Learning) elapsed = 0L
        start()
    }

    override fun restart() = jumpTo(0)

    override fun skipForward() = skipBy(options.skipCount)

    override fun skipBack() = skipBy(-options.skipCount)

    override fun seekTo(index: Int) = jumpTo(index)

    override fun onDrawn(presentation: Long, timeNanos: Long) {
        if (presentation == this.presentation) drawn.complete(timeNanos)
    }

    private fun skipBy(delta: Int) {
        jumpTo(max(shownIndex, 0) + delta)
    }

    /** Shows a word at once, and keeps playing from there when it was playing. */
    private fun jumpTo(index: Int) {
        if (tokens.isEmpty()) return
        val wasPlaying = state.value == SchedulerState.Playing
        stop()
        val event = show(index.coerceIn(0, tokens.lastIndex), clock.nowNanos(), frame = null)
        if (!mutableEvents.tryEmit(event)) scope.launch { mutableEvents.emit(event) }
        elapsed = 0L
        if (wasPlaying && !isAtStill()) start() else mutableState.value = SchedulerState.Paused
    }

    private fun start() {
        stop()
        mutableState.value = SchedulerState.Playing
        PlaybackTrace.startRun()
        earliestNext = Long.MIN_VALUE
        if (shownIndex >= 0) origin = clock.nowNanos() - elapsed - offsets[shownIndex]
        job = scope.launch {
            if (shownIndex < 0) {
                val frame = clock.awaitFrame()
                origin = frame
                mutableEvents.emit(show(0, frame, frame))
                if (isAtStill()) return@launch waitAtStill()
            }
            // A word that was drawn before this start has no delay to make up for.
            if (!drawn.isCompleted) makeUpForLateDraw(drawn.await())
            while (shownIndex < tokens.lastIndex) {
                val next = shownIndex + 1
                val frame = awaitFrameFor(next)
                mutableEvents.emit(show(next, deadline(next), frame))
                if (isAtStill()) return@launch waitAtStill()
                makeUpForLateDraw(drawn.await())
            }
            mutableState.value = SchedulerState.Finished
        }
    }

    private fun isAtStill() = tokens.getOrNull(shownIndex)?.still != null

    private fun waitAtStill() {
        elapsed = 0L
        PlaybackTrace.paused()
        mutableState.value = SchedulerState.Paused
    }

    private fun stop() {
        job?.cancel()
        job = null
    }

    private fun deadline(index: Int) = origin + offsets[index]

    /** Sleeps until shortly before the word is due, so that there are no callbacks in between. */
    private suspend fun awaitFrameFor(index: Int): Long {
        while (true) {
            val period = clock.refreshPeriodNanos
            val due = max(deadline(index) - period / 2, earliestNext)
            val sleepMs = (due - clock.nowNanos() - period) / NANOS_PER_MS
            if (sleepMs > 0) delay(sleepMs)
            val frame = clock.awaitFrame()
            if (frame >= due) return frame
        }
    }

    private fun show(index: Int, deadline: Long, frame: Long?): ScheduledToken {
        shownIndex = index
        presentation++
        drawn = CompletableDeferred()
        // There is no word to be drawn.
        if (isAtStill()) drawn.complete(clock.nowNanos())
        PlaybackTrace.dispatched(index, deadline, frame)
        return ScheduledToken(index, tokens[index], deadline, presentation)
    }

    /**
     * Moves the timeline when the word on screen was drawn so late that keeping it would cut the
     * word short. Rounding to a frame and drawing within it took up to 1.6 periods in normal playback
     * on a Pixel 7. Moving for those would slow down the reading.
     */
    private fun makeUpForLateDraw(drawnAt: Long) {
        earliestNext = Long.MIN_VALUE
        if (shownIndex >= tokens.lastIndex) return
        val period = clock.refreshPeriodNanos
        if (drawnAt - deadline(shownIndex) <= 2 * period) return
        val dwell = offsets[shownIndex + 1] - offsets[shownIndex]
        val next = drawnAt + max(period, dwell - period)
        val shift = next - deadline(shownIndex + 1)
        if (shift <= 0) return
        origin += shift
        earliestNext = next
        PlaybackTrace.rebased(shownIndex, shift)
    }

    private fun elapsedNow(): Long {
        if (shownIndex < 0 || !drawn.isCompleted) return 0L
        return max(0L, clock.nowNanos() - deadline(shownIndex))
    }

    private fun computeOffsets(tokens: List<Token>, options: PlaybackOptions): LongArray {
        val offsets = LongArray(tokens.size + 1)
        tokens.forEachIndexed { index, token ->
            offsets[index + 1] = offsets[index] + wordDelayNanos(token, options, index)
        }
        return offsets
    }
}
