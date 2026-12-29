package org.tomasino.stutter.tokenizer

data class Token(
    val text: String,
    val isSentenceEnd: Boolean,
    val isOtherPunctuation: Boolean,
    val isNumeric: Boolean,
    val isShortWord: Boolean,
    val isLongWord: Boolean,
    val isParagraphEnd: Boolean = false,
    /** Ordinal of the source word before hyphenation. Stable when max word length changes. */
    val wordIndex: Int = 0,
    val cues: Cues = Cues.NONE,
    /** The hyphen at the end is not in the book. It shows that the word goes on. */
    val hasAddedHyphen: Boolean = false,
    /**
     * Set when this is not a word. [wordIndex] is then that of its first word, or for a picture that
     * of the word after it.
     */
    val still: Still? = null,
)

/** The rest that the text asks for after a word. */
enum class Rest { None, Clause, Sentence }

/** What a word means for the reader of a story. */
data class Cues(
    val rest: Rest = Rest.None,
    /** Inside quotation marks. */
    val isSpeech: Boolean = false,
    /** The last word before someone else starts to speak. */
    val isBeforeNewSpeaker: Boolean = false,
    /** Part of a name that the chapter has not mentioned before. */
    val isNewName: Boolean = false,
) {
    companion object {
        val NONE = Cues()
    }
}

interface Tokenizer {
    fun tokenize(text: String, languageTag: String?): List<Token>
}
