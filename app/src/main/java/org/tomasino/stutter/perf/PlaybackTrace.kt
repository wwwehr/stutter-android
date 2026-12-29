package org.tomasino.stutter.perf

import android.annotation.SuppressLint
import android.os.Build
import android.os.Debug
import android.os.Trace
import org.tomasino.stutter.BuildConfig

/**
 * Timing of the last words shown, for `scripts/perf-run.sh`. On only in the perf build type. Holds
 * positions and times, never text, titles or ids. All times are [System.nanoTime]. Must be used
 * from the main thread, except [count].
 */
object PlaybackTrace {
    enum class Counter {
        AppearanceApplied, WidthHit, WidthMiss, WidthClear, ScreenComposed, WordComposed, Redraw, Tokenized,
    }

    enum class Kind { Word, Rebase, Stall, Pause, Refresh }

    const val ENABLED = BuildConfig.PLAYBACK_TRACE
    private const val CAPACITY = 8_192
    private const val MISSING = -1L
    /** How far back a drawn word is looked for. More words than this never wait for a draw. */
    private const val LOOKBACK = 64

    private val kinds = if (ENABLED) IntArray(CAPACITY) else IntArray(0)
    private val generations = if (ENABLED) IntArray(CAPACITY) else IntArray(0)
    private val chapters = if (ENABLED) IntArray(CAPACITY) else IntArray(0)
    private val tokens = if (ENABLED) IntArray(CAPACITY) else IntArray(0)
    /** Deadline, dispatch, frame and draw time of a word. Other kinds use the first two. */
    private val times = if (ENABLED) LongArray(CAPACITY * TIMES) else LongArray(0)
    private val counters = java.util.concurrent.atomic.AtomicLongArray(Counter.entries.size)
    private val runtimeAtReset = LongArray(RUNTIME_STATS.size)

    private var size = 0L
    private var generation = 0
    private var refreshPeriod = 0L

    /** The chapter that the following words belong to. */
    var chapter = 0

    fun reset() {
        size = 0
        refreshPeriod = 0
        for (index in 0 until counters.length()) counters.set(index, 0)
        RUNTIME_STATS.forEachIndexed { index, name -> runtimeAtReset[index] = runtimeStat(name) }
    }

    fun count(counter: Counter) {
        if (ENABLED) counters.incrementAndGet(counter.ordinal)
    }

    fun startRun() {
        if (ENABLED) generation++
    }

    /** [frame] is null when the word was not shown from a frame callback. */
    fun dispatched(token: Int, deadline: Long, frame: Long?) {
        if (ENABLED) add(Kind.Word, token, deadline, System.nanoTime(), frame ?: MISSING)
    }

    fun rebased(token: Int, shift: Long) {
        if (ENABLED) add(Kind.Rebase, token, System.nanoTime(), shift)
    }

    fun stalled(start: Long, end: Long) {
        if (ENABLED) add(Kind.Stall, -1, start, end)
    }

    fun paused() {
        if (ENABLED) add(Kind.Pause, -1, System.nanoTime())
    }

    fun refreshRate(hz: Float) {
        if (!ENABLED || hz <= 0f) return
        val period = (1_000_000_000.0 / hz).toLong()
        if (period == refreshPeriod) return
        refreshPeriod = period
        add(Kind.Refresh, -1, System.nanoTime(), period)
    }

    /** Starts the marker that ties a word to its frame in Perfetto. Pair with [endDraw]. */
    @SuppressLint("UnclosedTrace")
    fun beginDraw(token: Int) {
        if (!ENABLED) return
        Trace.beginSection("stutter.draw $generation $chapter $token")
        var sequence = size - 1
        val oldest = maxOf(0L, size - LOOKBACK)
        while (sequence >= oldest) {
            val slot = (sequence % CAPACITY).toInt()
            if (kinds[slot] == Kind.Word.ordinal && tokens[slot] == token && chapters[slot] == chapter) {
                val draw = slot * TIMES + TIMES - 1
                if (times[draw] == MISSING) times[draw] = System.nanoTime() else count(Counter.Redraw)
                return
            }
            sequence--
        }
    }

    fun endDraw() {
        if (ENABLED) Trace.endSection()
    }

    fun toCsv(): String = buildString {
        append("#counters")
        Counter.entries.forEach { append(' ').append(it.name).append('=').append(counters.get(it.ordinal)) }
        RUNTIME_STATS.forEachIndexed { index, name ->
            val now = runtimeStat(name)
            val value = if (now < 0) "unavailable" else (now - runtimeAtReset[index]).toString()
            append(' ').append(name).append('=').append(value)
        }
        append('\n')
        append("#device sdk=").append(Build.VERSION.SDK_INT).append(" version=").append(BuildConfig.VERSION_NAME)
        append(" dropped=").append(maxOf(0L, size - CAPACITY)).append('\n')
        append("kind,generation,chapter,token,deadline,dispatch,frame,draw\n")
        for (sequence in maxOf(0L, size - CAPACITY) until size) {
            val slot = (sequence % CAPACITY).toInt()
            append(Kind.entries[kinds[slot]].name)
            append(',').append(generations[slot]).append(',').append(chapters[slot]).append(',').append(tokens[slot])
            for (index in 0 until TIMES) {
                append(',')
                val time = times[slot * TIMES + index]
                if (time != MISSING) append(time)
            }
            append('\n')
        }
    }

    private fun add(kind: Kind, token: Int, first: Long, second: Long = MISSING, third: Long = MISSING) {
        val slot = (size++ % CAPACITY).toInt()
        kinds[slot] = kind.ordinal
        generations[slot] = generation
        chapters[slot] = chapter
        tokens[slot] = token
        times[slot * TIMES] = first
        times[slot * TIMES + 1] = second
        times[slot * TIMES + 2] = third
        times[slot * TIMES + 3] = MISSING
    }

    private fun runtimeStat(name: String): Long = Debug.getRuntimeStat(name)?.toLongOrNull() ?: -1L
}

private const val TIMES = 4
private val RUNTIME_STATS = arrayOf(
    "art.gc.gc-count", "art.gc.gc-time", "art.gc.blocking-gc-time", "art.gc.bytes-allocated",
)
