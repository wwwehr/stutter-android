package org.tomasino.stutter.tokenizer

import org.tomasino.stutter.hyphenation.Hyphenator

/** [beforeParagraph] runs often, so that it can throw to stop the work early. */
fun buildTokensForText(
    text: String,
    languageTag: String?,
    maxWordLength: Int,
    tokenizer: Tokenizer,
    hyphenator: Hyphenator,
    beforeParagraph: () -> Unit = {},
): List<Token> {
    if (text.isBlank()) return emptyList()
    val paragraphs = splitParagraphs(text)
    if (paragraphs.isEmpty()) return emptyList()

    val combined = mutableListOf<Token>()
    val classifier = TokenClassifier()
    val cues = StoryCues(languageTag)
    var nextWordIndex = 0
    paragraphs.forEachIndexed { position, paragraph ->
        beforeParagraph()
        stillIn(paragraph)?.let { still ->
            // Its words still count, so that positions stay valid in books that were read before.
            combined.add(stillToken(still, nextWordIndex))
            nextWordIndex += readAsText(still).sumOf { tokenizer.tokenize(it, languageTag).size }
            return@forEachIndexed
        }
        val rawTokens = tokenizer.tokenize(paragraph, languageTag)
        if (rawTokens.isEmpty()) return@forEachIndexed
        val splitTokens = rawTokens.flatMap { rawToken ->
            val sourceWordIndex = nextWordIndex++
            splitLongTokens(
                tokens = listOf(rawToken),
                languageTag = languageTag,
                maxWordLength = maxWordLength,
                hyphenator = hyphenator,
                classifier = classifier,
            ).map { it.copy(wordIndex = sourceWordIndex) }
        }
        if (splitTokens.isEmpty()) return@forEachIndexed
        // A picture does not interrupt a speech.
        val nextText = (position + 1..paragraphs.lastIndex).firstOrNull { stillIn(paragraphs[it]) == null }
        val annotated = cues.annotate(splitTokens, nextText?.let(paragraphs::get))
        if (cues.isNewSpeaker && combined.isNotEmpty()) {
            val last = combined.last()
            combined[combined.lastIndex] = last.copy(cues = last.cues.copy(isBeforeNewSpeaker = true))
        }
        annotated.forEachIndexed { index, token ->
            combined.add(token.copy(isParagraphEnd = index == splitTokens.lastIndex))
        }
    }
    return combined
}

private fun stillToken(still: Still, wordIndex: Int) = Token(
    text = "",
    isSentenceEnd = false,
    isOtherPunctuation = false,
    isNumeric = false,
    isShortWord = false,
    isLongWord = false,
    wordIndex = wordIndex,
    still = still,
)

/** A paragraph as it stands in the book. The word that was asked for is at [wordStart] until [wordEnd]. */
data class ParagraphText(val text: String, val wordStart: Int, val wordEnd: Int)

/** The paragraph around the word at [index], or null when there is no word. */
fun paragraphAt(tokens: List<Token>, index: Int, languageTag: String?): ParagraphText? {
    val current = tokens.getOrNull(index)?.takeIf { it.still == null } ?: return null
    var start = index
    while (start > 0 && !tokens[start - 1].isParagraphEnd && tokens[start - 1].still == null) start--
    val separator = if (separatesWordsWithSpaces(languageTag)) " " else ""
    val text = StringBuilder()
    var wordStart = 0
    var wordEnd = 0
    var position = start
    while (position < tokens.size) {
        val token = tokens[position]
        val isNewWord = position == start || tokens[position - 1].wordIndex != token.wordIndex
        if (isNewWord && position > start) text.append(separator)
        if (isNewWord && token.wordIndex == current.wordIndex) wordStart = text.length
        text.append(if (token.hasAddedHyphen) token.text.dropLast(1) else token.text)
        if (token.wordIndex == current.wordIndex) wordEnd = text.length
        if (token.isParagraphEnd) break
        position++
    }
    return ParagraphText(text.toString(), wordStart, wordEnd)
}

/**
 * The start of the sentence that is being read at [index]. Within its first few words it is the
 * sentence before, because that is the one a reader who goes back has just missed.
 */
fun previousSentence(tokens: List<Token>, index: Int): Int {
    if (tokens.isEmpty()) return 0
    val start = sentenceStart(tokens, index.coerceIn(tokens.indices))
    return if (index - start < JUST_STARTED && start > 0) sentenceStart(tokens, start - 1) else start
}

/** The start of the next sentence, or the last word when there is none. */
fun nextSentence(tokens: List<Token>, index: Int): Int {
    var next = index + 1
    while (next < tokens.size && !startsSentence(tokens, next)) next++
    return next.coerceAtMost(tokens.lastIndex.coerceAtLeast(0))
}

private fun sentenceStart(tokens: List<Token>, index: Int): Int {
    var start = index
    while (!startsSentence(tokens, start)) start--
    return start
}

private fun startsSentence(tokens: List<Token>, index: Int): Boolean {
    val before = tokens.getOrNull(index - 1) ?: return true
    return before.cues.rest == Rest.Sentence || before.isParagraphEnd || before.still != null
}

/** At 400 words per minute this is about the time it takes to notice and swipe. */
private const val JUST_STARTED = 6

/** Index of the first token belonging to [wordIndex], or the nearest one available. */
fun tokenIndexForWord(tokens: List<Token>, wordIndex: Int): Int {
    if (tokens.isEmpty()) return 0
    val found = tokens.binarySearchBy(wordIndex) { it.wordIndex }
    var index = if (found >= 0) found else (-found - 1).coerceAtMost(tokens.lastIndex)
    // The words of code and tables have no tokens of their own.
    if (found < 0 && index > 0 && tokens[index].wordIndex > wordIndex && tokens[index - 1].still != null) index--
    while (index > 0 && tokens[index - 1].wordIndex == tokens[index].wordIndex) index--
    return index
}

private fun splitParagraphs(text: String): List<String> {
    return text
        .split(PARAGRAPH_SEPARATOR)
        .map { it.trim() }
        .filter { it.isNotBlank() }
}

private val PARAGRAPH_SEPARATOR = Regex("""(?:\r?\n)[ \t\f]*\r?\n+""")
