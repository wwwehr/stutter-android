package org.tomasino.stutter.tokenizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tomasino.stutter.hyphenation.PatternHyphenator

class StoryCuesTest {
    private fun tokens(text: String, languageTag: String = "en") =
        buildTokensForText(text, languageTag, 13, IcuTokenizer(), PatternHyphenator())

    private fun List<Token>.texts(filter: (Cues) -> Boolean) = filter { filter(it.cues) }.map { it.text }

    @Test
    fun sentencesEndInsideQuotationMarksButNotAfterTitles() {
        val tokens = tokens("“It is over.” Mr. Darcy left at 5 p.m. with J. Smith (who knew). Was it I. Yes")

        assertEquals(listOf("over.”", "knew).", "I."), tokens.texts { it.rest == Rest.Sentence })
    }

    @Test
    fun questionsWithinASentenceRestLikeClauses() {
        val tokens = tokens("“What?” he said, and waited… then left. “Go!” She went.")

        assertEquals(listOf("“What?”", "said,", "waited…"), tokens.texts { it.rest == Rest.Clause })
        assertEquals(listOf("left.", "“Go!”", "went."), tokens.texts { it.rest == Rest.Sentence })
    }

    @Test
    fun speechIsWhatStandsBetweenQuotationMarks() {
        fun speech(text: String) = tokens(text).texts { it.isSpeech }

        assertEquals(listOf("“Come", "in,”", "“now.”"), speech("“Come in,” she said, “now.”"))
        assertEquals(listOf("\"Come", "in,\"", "\"now.\""), speech("\"Come in,\" she said, \"now.\""))
        assertEquals(listOf("„Komm", "rein“,"), speech("„Komm rein“, sagte sie."))
        assertEquals(listOf("‘Don’t", "go,’"), speech("‘Don’t go,’ said the boys’ aunt."))
        assertEquals(emptyList<String>(), speech("’Tis the boys’ house, ‘tis theirs."))
    }

    @Test
    fun speakersChangeOnlyBetweenFinishedSpeeches() {
        fun last(text: String) = tokens(text).texts { it.isBeforeNewSpeaker }

        assertEquals(listOf("Ann.”", "Bob.”"), last("“Hi, Ann.”\n\n“Hi, Bob.”\n\n“Bye.”\n\nThey left."))
        // One speaker over two paragraphs: the first has no closing mark.
        assertEquals(emptyList<String>(), last("“I was born.\n\n“Then I grew up.”"))
        assertEquals(emptyList<String>(), last("It rained.\n\n“Hi.”"))
    }

    @Test
    fun aSpeechOfSeveralParagraphsClosesOnlyInTheLast() {
        fun check(open: String, close: String) {
            val tokens = tokens(
                "${open}I was born.\n\n${imageParagraph(0)}\n\n${open}Then I grew.$close He sat.\n\n${open}Did you?$close",
            )
            assertEquals(
                listOf("${open}I", "was", "born.", "${open}Then", "I", "grew.$close", "${open}Did", "you?$close"),
                tokens.texts { it.isSpeech },
            )
            // The same person goes on after the first paragraph, and someone else answers at the end.
            assertEquals(listOf("sat."), tokens.texts { it.isBeforeNewSpeaker })
        }
        check("“", "”")
        check("\"", "\"")
        check("‘", "’")
        check("'", "'")
    }

    @Test
    fun aForgottenClosingMarkEndsWithItsParagraph() {
        val tokens = tokens("“Come in, she said.\n\nIt rained.\n\n‘Tis late.\n\n‘Tis cold.")

        assertEquals(listOf("“Come", "in,", "she", "said."), tokens.texts { it.isSpeech })
    }

    @Test
    fun namesAreNewOnlyOnce() {
        val text = "Suddenly the dragon Vhagarion saw Rhaena. She called Vhagarion’s name, and I’ll say Rhaena ran."

        assertEquals("VhagarionRhaena.", tokens(text).texts { it.isNewName }.joinToString("") { it.removeSuffix("-") })
        assertEquals(listOf("Rome—"), tokens("He loved Rome—and he left.").texts { it.isNewName })
        assertEquals(emptyList<String>(), tokens("Er sah den Hund und das Haus.", "de").texts { it.isNewName })
    }

    @Test
    fun picturesTakeNoWordIndex() {
        val plain = tokens("One two.\n\nThree.")
        val withPictures = tokens(
            listOf(imageParagraph(0), "One two.", imageParagraph(1), "Three.", imageParagraph(2)).joinToString("\n\n"),
        )

        assertEquals(listOf(0, null, null, 1, null, 2), withPictures.map { (it.still as Still.Picture?)?.index })
        assertEquals(plain.map { it.text to it.wordIndex }, withPictures.filter { it.still == null }.map { it.text to it.wordIndex })
        // The picture comes back together with the word after it.
        assertEquals(3, tokenIndexForWord(withPictures, 2))
        assertNull(plain.first().still)
    }

    @Test
    fun goesBackToTheSentenceThatWasMissed() {
        val tokens = tokens("One two three. A b c d e f g h i. Last one here.")

        assertEquals(0, previousSentence(tokens, 5))
        assertEquals(3, previousSentence(tokens, 10))
        assertEquals(3, previousSentence(tokens, 12))
        assertEquals(0, previousSentence(tokens, 1))
        assertEquals(12, nextSentence(tokens, 4))
        assertEquals(14, nextSentence(tokens, 13))
        assertEquals(0, previousSentence(emptyList(), 0))
        assertEquals(0, nextSentence(emptyList(), 0))
    }
}
