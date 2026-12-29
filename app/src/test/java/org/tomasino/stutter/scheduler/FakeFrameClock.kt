package org.tomasino.stutter.scheduler

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler

/**
 * Frames at exact multiples of the refresh period on virtual time. Virtual time has whole
 * milliseconds only, so a frame callback runs up to a millisecond after its frame time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FakeFrameClock(
    private val time: TestCoroutineScheduler,
    override var refreshPeriodNanos: Long = NANOS_PER_MS,
) : FrameClock {
    private var lastFrame = -1L

    /** While the main thread is blocked, neither frames nor draws happen. In milliseconds. */
    var blocked: LongRange = LongRange.EMPTY

    /** How often a frame was asked for. */
    var frameRequests = 0
        private set

    override fun nowNanos(): Long = maxOf(time.currentTime * NANOS_PER_MS, lastFrame)

    override suspend fun awaitFrame(): Long {
        frameRequests++
        waitUntilUnblocked()
        val now = time.currentTime * NANOS_PER_MS
        var frame = (now + refreshPeriodNanos - 1) / refreshPeriodNanos * refreshPeriodNanos
        if (frame <= lastFrame) frame = (lastFrame / refreshPeriodNanos + 1) * refreshPeriodNanos
        delay((frame - now + NANOS_PER_MS - 1) / NANOS_PER_MS)
        if (time.currentTime in blocked) {
            waitUntilUnblocked()
            // Like Choreographer, a late callback gets the time of the latest frame.
            frame = time.currentTime * NANOS_PER_MS / refreshPeriodNanos * refreshPeriodNanos
        }
        lastFrame = maxOf(frame, lastFrame)
        return frame
    }

    suspend fun waitUntilUnblocked() {
        if (time.currentTime in blocked) delay(blocked.last + 1 - time.currentTime)
    }
}

/** Draws every word that [scheduler] shows, [drawMs] after it was shown. */
@OptIn(ExperimentalCoroutinesApi::class)
class FakeScreen(
    private val scope: CoroutineScope,
    private val time: TestCoroutineScheduler,
    private val scheduler: Scheduler,
    private val clock: FakeFrameClock,
    private val drawMs: Long = 0,
) {
    data class Drawn(val index: Int, val ms: Long, val deadlineNanos: Long)

    val drawn = mutableListOf<Drawn>()
    var latest: ScheduledToken? = null
        private set
    var isAttached = true
        set(value) {
            field = value
            if (value) latest?.let(::draw)
        }

    init {
        scope.launch {
            scheduler.events.collect {
                latest = it
                draw(it)
            }
        }
    }

    private fun draw(event: ScheduledToken) {
        scope.launch {
            delay(drawMs)
            clock.waitUntilUnblocked()
            // A newer word replaces one that was not drawn yet.
            if (!isAttached || latest !== event) return@launch
            drawn += Drawn(event.index, time.currentTime, event.targetTimeNanos)
            scheduler.onDrawn(event.presentation, time.currentTime * NANOS_PER_MS)
        }
    }
}
