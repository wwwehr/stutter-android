package org.tomasino.stutter.tokenizer

/** Something in the text that is looked at instead of read word by word. Playback waits for the reader. */
sealed interface Still {
    /** [index] is the number of the picture in its document. */
    data class Picture(val index: Int) : Still

    data class Code(val text: String) : Still

    /** The first row is usually the heading. Rows can have different numbers of cells. */
    data class Table(val rows: List<List<String>>) : Still
}

/** The paragraph that stands for a picture in the text of a chapter. */
fun imageParagraph(image: Int) = "$STILL_MARK$image"

/** The paragraph for program code or other text whose lines matter, or null when it is a single line. */
fun codeParagraph(code: String): String? {
    val lines = code.replace("\r\n", "\n").replace("\t", "    ").trimIndent().lines()
        .map { it.trimEnd() }
        .dropWhile { it.isEmpty() }
        .dropLastWhile { it.isEmpty() }
    return if (lines.size < 2) null else "$STILL_MARK$CODE" + lines.joinToString("$LINE_END")
}

/** The paragraph for a table. The cells must not contain tabs or line breaks. */
fun tableParagraph(rows: List<List<String>>): String {
    // Empty cells at the end would be lost when the text is trimmed.
    val filled = rows.map { row -> row.dropLastWhile { it.isEmpty() } }
    return "$STILL_MARK$TABLE" + filled.joinToString("$LINE_END") { it.joinToString("\t") }
}

/** What [paragraph] stands for, or null when it is text to be read. */
internal fun stillIn(paragraph: String): Still? {
    if (!paragraph.startsWith(STILL_MARK) || paragraph.length < 2) return null
    val content = paragraph.drop(2)
    return when (paragraph[1]) {
        CODE -> Still.Code(content.replace(LINE_END, '\n'))
        TABLE -> Still.Table(content.split(LINE_END).map { it.split('\t') })
        else -> paragraph.drop(1).toIntOrNull()?.let(Still::Picture)
    }
}

/**
 * The text of a chapter as it was before there were stills: without pictures, and with code and
 * tables as paragraphs. Positions count these words, so that they mean the same place in both.
 */
fun withoutStills(text: String): String =
    text.split("\n\n")
        .flatMap { paragraph -> stillIn(paragraph)?.let(::readAsText) ?: listOf(paragraph) }
        .joinToString("\n\n")

/** The paragraphs that would be read if [still] were not one. */
internal fun readAsText(still: Still): List<String> = when (still) {
    is Still.Picture -> emptyList()
    is Still.Code -> listOf(still.text)
    is Still.Table -> still.rows.map { it.joinToString(" ") }
}.map { it.replace(SPACES, " ").trim() }.filter { it.isNotEmpty() }

/** Object replacement character. Does not occur in the words of a book. */
private const val STILL_MARK = '\uFFFC'
private const val CODE = 'c'
private const val TABLE = 't'

/** Keeps the lines of one block together, because an empty line separates paragraphs. */
private const val LINE_END = '\u2028'
private val SPACES = Regex("\\s+")
