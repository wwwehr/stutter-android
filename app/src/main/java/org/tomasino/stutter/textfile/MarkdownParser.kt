package org.tomasino.stutter.textfile

import org.commonmark.ext.footnotes.FootnotesExtension
import org.commonmark.ext.front.matter.YamlFrontMatterExtension
import org.commonmark.ext.front.matter.YamlFrontMatterVisitor
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.tomasino.stutter.epub.EpubTextExtractor
import org.tomasino.stutter.library.ChapterContent

internal class MarkdownDocument(val title: String?, val chapters: List<ChapterContent>)

/** Reads Markdown as the text it stands for, by way of the HTML that the EPUB extractor understands. */
internal object MarkdownParser {
    private val extensions = listOf(
        TablesExtension.create(),
        StrikethroughExtension.create(),
        TaskListItemsExtension.create(),
        FootnotesExtension.create(),
        YamlFrontMatterExtension.create(),
    )
    private val parser = Parser.builder().extensions(extensions).build()
    private val renderer = HtmlRenderer.builder().extensions(extensions).build()

    fun parse(markdown: String): MarkdownDocument {
        val root = parser.parse(markdown)
        val frontMatter = YamlFrontMatterVisitor().also(root::accept).data
        val html = Jsoup.parse(renderer.render(root))
        // Footnote numbers would be glued to the word before them.
        html.select(".footnote-ref, .footnote-backref").remove()

        val headings = html.select("h1, h2, h3, h4, h5, h6").toList().filter { it.text().isNotBlank() }
        val chapterHeadings = chapterHeadings(headings)
        chapterHeadings.forEachIndexed { index, heading -> heading.attr("id", ID_PREFIX + index) }

        val section = EpubTextExtractor.extract(html)
        val titlesByStart = sortedMapOf<Int, String?>(0 to null)
        chapterHeadings.forEachIndexed { index, heading ->
            section.anchors[ID_PREFIX + index]?.let { titlesByStart[it] = heading.text() }
        }
        val starts = titlesByStart.keys.toList()
        val chapters = starts.mapIndexedNotNull { index, start ->
            val end = starts.getOrElse(index + 1) { section.blocks.size }
            if (start >= end) return@mapIndexedNotNull null
            ChapterContent(titlesByStart[start], section.blocks.subList(start, end).joinToString("\n\n"))
        }
        val title = frontMatter["title"]?.firstOrNull()?.trim()?.ifEmpty { null }
            ?: headings.singleOrNull { it.normalName() == "h1" }?.text()
        return MarkdownDocument(title, chapters)
    }

    /** The highest level used more than once, so that a single title above the sections is no chapter. */
    private fun chapterHeadings(headings: List<Element>): List<Element> =
        headings.groupBy { it.normalName() }.toSortedMap().values.firstOrNull { it.size > 1 }.orEmpty()

    private const val ID_PREFIX = "stutter-chapter-"
}
