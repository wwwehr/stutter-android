package org.tomasino.stutter.textfile

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownParserTest {
    private fun text(markdown: String) = MarkdownParser.parse(markdown).chapters.joinToString("\n\n") { it.text }
    private fun chapters(markdown: String) = MarkdownParser.parse(markdown).chapters.map { it.title to it.text }

    @Test
    fun symbolsAreNotRead() {
        assertEquals("Some bold, italic, gone and code.", text("Some **bold**, _italic_, ~~gone~~ and `code`."))
        assertEquals("See the site now", text("See [the site](https://a.example \"t\") now ![a photo](p.png)"))
        assertEquals("one\n\ntwo\n\ndone\n\nquoted", text("- one\n- two\n- [x] done\n\n> quoted\n\n---\n"))
        assertEquals("A B\n\n1 2", text("| A | B |\n|---|:-:|\n| 1 | 2 |"))
        assertEquals("Raw html", text("<div align=\"center\"><b>Raw</b> html</div>\n\n<!-- hidden -->"))
        assertEquals("A claim.\n\nThe proof.", text("A claim[^1].\n\n[^1]: The proof."))
        assertEquals("wrapped line", text("wrapped\nline"))
    }

    @Test
    fun repeatedTopHeadingsBecomeChapters() {
        assertEquals(
            listOf(null to "Before", "One" to "One\n\na\n\nSub\n\nb", "Two" to "Two\n\nc"),
            chapters("Before\n\n# *One*\n\na\n\n## Sub\n\nb\n\n# Two\n\nc"),
        )
    }

    @Test
    fun singleTitleIsNotAChapter() {
        val document = MarkdownParser.parse("# Book\n\n## One\n\na\n\n## Two\n\nb")
        assertEquals("Book", document.title)
        assertEquals(listOf(null, "One", "Two"), document.chapters.map { it.title })
    }

    @Test
    fun textWithoutRepeatedHeadingsIsOneChapter() {
        assertEquals(listOf(null to "Just text"), chapters("Just text"))
        assertEquals(listOf(null to "Title\n\n# a # b"), chapters("# Title\n\n```\n# a\n# b\n```"))
        assertEquals(emptyList<Any>(), chapters("<!-- nothing -->"))
    }

    @Test
    fun frontMatterGivesTheTitleAndIsNotRead() {
        val document = MarkdownParser.parse("---\ntitle: My Post\ndate: 2024-01-01\n---\n\n# Heading\n\nBody")
        assertEquals("My Post", document.title)
        assertEquals("Heading\n\nBody", document.chapters.single().text)
    }
}
