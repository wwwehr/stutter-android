package org.tomasino.stutter.reader

import org.tomasino.stutter.scheduler.NANOS_PER_MS
import org.tomasino.stutter.scheduler.wordDelayNanos
import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.tokenizer.Still
import org.tomasino.stutter.tokenizer.Token

/**
 * What is needed to time a chapter at any speed without keeping its words: how many there are of
 * each kind, and the kinds of the first ones, which slow start stretches.
 */
class ChapterTiming(tokens: List<Token>) {
    private val opening = tokens.take(PlaybackOptions.MAX_SLOW_START).map { it.kind() }
    private val counts = tokens.asSequence()
        .drop(PlaybackOptions.MAX_SLOW_START)
        .groupingBy { it.kind() }
        .eachCount()

    fun durationMs(options: PlaybackOptions): Long {
        val openingNanos = opening.withIndex().sumOf { (index, kind) -> wordDelayNanos(kind, options, index) }
        val otherNanos = counts.entries.sumOf { (kind, count) ->
            wordDelayNanos(kind, options, PlaybackOptions.MAX_SLOW_START) * count
        }
        return (openingNanos + otherNanos) / NANOS_PER_MS
    }

    private fun Token.kind() = copy(
        text = "",
        wordIndex = 0,
        cues = cues.copy(isSpeech = false),
        hasAddedHyphen = false,
        still = still?.let { Still.Picture(0) },
    )
}

/** For each word, the time until the last word of the chapter appears. */
internal fun remainingTimesMs(tokens: List<Token>, options: PlaybackOptions): LongArray {
    val remaining = LongArray(tokens.size)
    var nanos = 0L
    for (index in tokens.lastIndex - 1 downTo 0) {
        nanos += wordDelayNanos(tokens[index], options, index)
        remaining[index] = nanos / NANOS_PER_MS
    }
    return remaining
}

/** Time for all chapters after [chapterIndex], or null while some of them are not counted yet. */
internal fun laterChaptersMs(
    timings: Map<Int, ChapterTiming>,
    chapterIndex: Int,
    chapterCount: Int,
    options: PlaybackOptions,
): Long? {
    var total = 0L
    for (index in chapterIndex + 1 until chapterCount) {
        total += (timings[index] ?: return null).durationMs(options)
    }
    return total
}

internal data class HoursAndMinutes(val hours: Int, val minutes: Int)

/** Rounds down. */
internal fun hoursAndMinutes(ms: Long): HoursAndMinutes {
    val minutes = (ms / 60_000L).toInt()
    return HoursAndMinutes(hours = minutes / 60, minutes = minutes % 60)
}
