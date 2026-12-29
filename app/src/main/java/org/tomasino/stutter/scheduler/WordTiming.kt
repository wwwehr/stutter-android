package org.tomasino.stutter.scheduler

import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.settings.ReadingMode
import org.tomasino.stutter.tokenizer.Rest
import org.tomasino.stutter.tokenizer.Token
import kotlin.math.max

internal const val NANOS_PER_MS = 1_000_000L

private const val NANOS_PER_MINUTE = 60_000_000_000.0

/**
 * How long [token] stays on screen when it is word number [index] of its chapter. In nanoseconds,
 * because whole milliseconds would add up to a different speed over a chapter.
 */
internal fun wordDelayNanos(token: Token, options: PlaybackOptions, index: Int): Long {
    if (token.still != null) return AFTER_STILL_NANOS
    when (options.mode) {
        ReadingMode.Classic -> Unit
        ReadingMode.Blaze -> return BLAZE.delayNanos(token, options.wpm)
        ReadingMode.Learning -> return LEARNING.delayNanos(token, options.wpm)
    }

    var delay = NANOS_PER_MINUTE / options.wpm
    if (token.isParagraphEnd) delay *= options.paragraphDelay
    if (token.isSentenceEnd) delay *= options.sentenceDelay
    if (token.isOtherPunctuation) delay *= options.otherPuncDelay
    if (token.isShortWord) delay *= options.shortWordDelay
    if (token.isLongWord) delay *= options.longWordDelay
    if (token.isNumeric) delay *= options.numericDelay

    if (options.slowStartCount > 1) {
        val slowStartRemaining = max(1, options.slowStartCount - index)
        delay *= slowStartRemaining
    }

    return delay.toLong()
}

/** After a picture was dismissed, the eyes need a moment to find the place of the word. */
private const val AFTER_STILL_NANOS = 400 * NANOS_PER_MS

/**
 * Reasons to stay longer are added up, so that two of them do not make a long stop. They are shares
 * of the time of a plain word, so that the rhythm stays the same at any speed.
 *
 * @param mean the time of a word of a typical book. Makes the speed include the pauses.
 */
private class Rhythm(
    val longWord: Double,
    val number: Double,
    val clause: Double,
    val sentence: Double,
    val paragraph: Double,
    val newSpeaker: Double,
    val newName: Double,
    val mean: Double,
) {
    fun delayNanos(token: Token, wpm: Int): Long {
        var units = 1.0
        if (token.isLongWord) units += longWord
        if (token.isNumeric) units += number
        units += when (token.cues.rest) {
            Rest.None -> 0.0
            Rest.Clause -> clause
            Rest.Sentence -> sentence
        }
        if (token.isParagraphEnd) units += paragraph
        if (token.cues.isBeforeNewSpeaker) units += newSpeaker
        if (token.cues.isNewName) units += newName
        return (NANOS_PER_MINUTE / wpm / mean * units).toLong()
    }
}

/**
 * The mean is that of six whole novels: Alice, War of the Worlds, Secret Garden, Dracula, Pride and
 * Prejudice, Sherlock Holmes.
 */
private val BLAZE = Rhythm(
    longWord = 0.35,
    number = 0.5,
    clause = 0.4,
    sentence = 1.0,
    paragraph = 0.5,
    newSpeaker = 0.5,
    newName = 0.6,
    mean = 1.14,
)

/**
 * At 200 words per minute, about half a second of rest after a sentence. The mean is that of five
 * whole books: two editions of Origin of Species, Hume's Treatise, Problems of Philosophy, Treatise on Light.
 */
private val LEARNING = Rhythm(
    longWord = 0.35,
    number = 0.8,
    clause = 0.5,
    sentence = 2.0,
    paragraph = 1.0,
    newSpeaker = 0.0,
    newName = 0.4,
    mean = 1.17,
)
