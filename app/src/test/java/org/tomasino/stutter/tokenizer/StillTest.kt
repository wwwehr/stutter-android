package org.tomasino.stutter.tokenizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tomasino.stutter.hyphenation.PatternHyphenator

class StillTest {
    private val code = "fun main() {\n\n    run(1)\n}"
    private val rows = listOf(listOf("Name", "Age"), listOf("Ann Lee", "41"), listOf("Bob", ""))
    private val shownRows = rows.dropLast(1) + listOf(listOf("Bob"))
    private val text = listOf("Look here.", codeParagraph(code)!!, "And now.", tableParagraph(rows), "The end.")
        .joinToString("\n\n")

    private fun tokens(text: String, maxWordLength: Int = 13, languageTag: String = "en") =
        buildTokensForText(text, languageTag, maxWordLength, IcuTokenizer(), PatternHyphenator())

    @Test
    fun codeAndTablesAreSingleStops() {
        val tokens = tokens(text)

        assertEquals(listOf("Look", "here.", "", "And", "now.", "", "The", "end."), tokens.map { it.text })
        assertEquals(listOf(Still.Code(code), Still.Table(shownRows)), tokens.mapNotNull { it.still })
    }

    @Test
    fun positionsMeanTheSamePlaceAsBefore() {
        val before = tokens(withoutStills(text))
        val after = tokens(text)

        for (word in listOf("Look", "And", "The", "end.")) {
            assertEquals(before.single { it.text == word }.wordIndex, after.single { it.text == word }.wordIndex)
        }
        // A bookmark inside the table leads to the table.
        val inTable = before.single { it.text == "Lee" }.wordIndex
        assertEquals(Still.Table(shownRows), after[tokenIndexForWord(after, inTable)].still)
    }

    @Test
    fun aSingleLineIsReadLikeText() {
        assertNull(codeParagraph("\n  git status  \n"))
        assertNull(stillIn("Text"))
        assertNull(stillIn("\uFFFC"))
    }

    @Test
    fun paragraphLooksAsInTheBook() {
        val source = "First one.\n\nAn extraordinarily well-known counterrevolutionary spoke.\n\nLast."
        val tokens = tokens(source, maxWordLength = 6)
        val index = tokens.indexOfLast { it.wordIndex == 5 }

        val paragraph = paragraphAt(tokens, index, "en")!!
        assertEquals("An extraordinarily well-known counterrevolutionary spoke.", paragraph.text)
        assertEquals("counterrevolutionary", paragraph.text.substring(paragraph.wordStart, paragraph.wordEnd))
        assertEquals("Last.", paragraphAt(tokens, tokens.lastIndex, "en")?.text)
        assertNull(paragraphAt(tokens(text), 2, "en"))
        assertEquals("And now.", paragraphAt(tokens(text), 4, "en")?.text)
        assertNull(paragraphAt(emptyList(), 0, "en"))
    }
}
