package org.tomasino.stutter.tokenizer

import java.util.Locale

/**
 * Finds the [Cues] of a chapter, one paragraph after another. It works from punctuation and capital
 * letters only, so it can be wrong. A wrong cue costs a moment or a tint, never a word.
 */
internal class StoryCues(languageTag: String?) {
    // Every German noun has a capital, so there it does not reveal a name.
    private val hasNames = languageTag?.let { Locale.forLanguageTag(it).language } != "de"
    private val knownNames = mutableSetOf<String>()

    /** Whether the paragraph before was speech that ended. The next speech is then someone else's. */
    private var hadSpeech = false

    /** Whether the last word added so far should get [Cues.isBeforeNewSpeaker]. */
    var isNewSpeaker = false
        private set

    /** Adds the cues to one paragraph. [nextParagraph] is the text after it. */
    fun annotate(tokens: List<Token>, nextParagraph: String? = null): List<Token> {
        val speech = findSpeech(tokens, nextParagraph)
        val rests = tokens.indices.map { restAfter(tokens[it].text, tokens.getOrNull(it + 1)?.text) }
        isNewSpeaker = hadSpeech && speech.isInSpeech.firstOrNull() == true
        hadSpeech = speech.isInSpeech.any { it } && !speech.isOpenAtEnd

        val newNames = findNewNames(tokens, rests)
        return tokens.mapIndexed { index, token ->
            token.copy(
                cues = Cues(
                    rest = rests[index],
                    isSpeech = speech.isInSpeech[index],
                    isNewName = index in newNames,
                ),
            )
        }
    }

    private fun restAfter(text: String, next: String?): Rest {
        val bare = text.trimEnd { it in CLOSERS }
        val last = bare.lastOrNull() ?: return Rest.None
        return when {
            last in CLAUSE_ENDS -> Rest.Clause
            last !in SENTENCE_ENDS -> Rest.None
            last == '.' && isAbbreviation(bare) -> Rest.None
            // "What?" he said. And also: wait... no.
            next?.firstOrNull { it.isLetter() }?.isLowerCase() == true -> Rest.Clause
            else -> Rest.Sentence
        }
    }

    private fun isAbbreviation(text: String): Boolean {
        val word = text.dropLast(1).trimStart { !it.isLetterOrDigit() }
        // Initials, as in J. or U.S. The word "I" does end sentences.
        val isInitial = word.length == 1 && word[0].isUpperCase() && word != "I"
        return isInitial || word.lowercase(Locale.ROOT) in ABBREVIATIONS
    }

    /** Indexes of the tokens that belong to a name which appears for the first time. */
    private fun findNewNames(tokens: List<Token>, rests: List<Rest>): Set<Int> {
        if (!hasNames) return emptySet()
        val found = mutableSetOf<Int>()
        var isStart = true
        var start = 0
        while (start < tokens.size) {
            var end = start + 1
            while (end < tokens.size && isSameWord(tokens[end - 1], tokens[end])) end++
            val first = tokens[start].text.first()
            // The first word of a sentence always has a capital, so it reveals nothing.
            val name = if (isStart || first in OPENERS || first == '(') null else nameIn(tokens.subList(start, end))
            if (name != null && knownNames.add(name)) found += start until end
            isStart = rests[end - 1] == Rest.Sentence
            start = end
        }
        return found
    }

    /** Words that only a dash connects are different words. */
    private fun isSameWord(before: Token, token: Token): Boolean =
        before.wordIndex == token.wordIndex && before.text != "-" && before.text.last() !in CLAUSE_ENDS

    private fun nameIn(parts: List<Token>): String? {
        val word = parts.joinToString("") { it.text.removeSuffix("-") }
            .trim { !it.isLetter() }
            .removeSuffix("'s").removeSuffix("\u2019s")
        val isName = word.length >= MIN_NAME_LENGTH && word[0].isUpperCase() && word.any { it.isLowerCase() } &&
            // I'll, I've
            word[1] !in APOSTROPHES &&
            word.lowercase(Locale.ROOT) !in ABBREVIATIONS
        return word.takeIf { isName }
    }

    private class Speech(val isInSpeech: BooleanArray, val isOpenAtEnd: Boolean)

    /**
     * In a speech of several paragraphs, each one opens with a quotation mark and only the last one
     * closes it. So a paragraph without a closing mark is speech up to its end, and the next one
     * starts afresh. That also keeps a forgotten mark from turning the rest of the chapter into speech.
     */
    private fun findSpeech(tokens: List<Token>, nextParagraph: String?): Speech {
        val result = BooleanArray(tokens.size)
        var closers = ""
        var openedAt = 0
        for ((index, token) in tokens.withIndex()) {
            val text = token.text
            for ((position, char) in text.withIndex()) {
                if (closers.isNotEmpty()) {
                    if (char in closers && (char !in APOSTROPHES || isClosingApostrophe(text, position))) closers = ""
                    result[index] = true
                } else if (char in SPEECH_MARKS && isOpening(text, position)) {
                    closers = SPEECH_MARKS.getValue(char)
                    openedAt = index
                    result[index] = true
                }
            }
        }
        val isOpen = closers.isNotEmpty()
        // Without its end, a single quotation mark was an apostrophe, as in 'tis, unless the speech
        // goes on in the next paragraph.
        if (isOpen && closers.all { it in APOSTROPHES } && !(openedAt == 0 && goesOn(tokens[0].text, nextParagraph))) {
            result.fill(false, openedAt)
            return Speech(result, isOpenAtEnd = false)
        }
        return Speech(result, isOpen)
    }

    private fun goesOn(firstWord: String, nextParagraph: String?): Boolean =
        nextParagraph?.firstOrNull() == firstWord.first() &&
            firstWord.filter { it.isLetter() }.lowercase(Locale.ROOT) !in ELISIONS

    private fun isOpening(text: String, position: Int): Boolean =
        text.take(position).none { it.isLetterOrDigit() } && position < text.lastIndex

    /** Only after punctuation, because the' and boys' end like speech does. */
    private fun isClosingApostrophe(text: String, position: Int): Boolean =
        text.getOrNull(position - 1)?.let { it in CLAUSE_ENDS || it in SENTENCE_ENDS } == true

    private companion object {
        const val MIN_NAME_LENGTH = 3
        const val APOSTROPHES = "'\u2019"
        const val SENTENCE_ENDS = ".!?\u2026\u3002\uFF01\uFF1F\u061F\u0964"
        const val CLAUSE_ENDS = ",;:\u2013\u2014\u2015\u3001\uFF0C\uFF1B\uFF1A\u060C\u061B"

        /** Quotation marks that open speech, with those that can end it. */
        val SPEECH_MARKS = mapOf(
            '"' to "\"",
            '\u201C' to "\u201D",
            '\u201E' to "\u201C\u201D",
            '\u00AB' to "\u00BB",
            '\u00BB' to "\u00AB",
            '\u300C' to "\u300D",
            '\'' to "'",
            '\u2018' to "\u2019",
        )
        val OPENERS = SPEECH_MARKS.keys
        val CLOSERS = (SPEECH_MARKS.values.joinToString("") + ")]*_").toSet()
        /** Words that start with an apostrophe. */
        val ELISIONS = setOf("tis", "twas", "twere", "twill", "twould", "em", "til", "cause", "bout", "round")
        val ABBREVIATIONS = setOf(
            "mr", "mrs", "ms", "mx", "dr", "st", "prof", "rev", "hon", "capt", "col", "gen", "lt", "sgt", "maj",
            "messrs", "mme", "mlle", "mt", "vs", "e.g", "i.e", "a.m", "p.m",
        )
    }
}
