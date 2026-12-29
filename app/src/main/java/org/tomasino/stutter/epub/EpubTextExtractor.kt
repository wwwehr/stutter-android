package org.tomasino.stutter.epub

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeFilter
import org.jsoup.select.NodeFilter.FilterResult
import org.tomasino.stutter.tokenizer.codeParagraph
import org.tomasino.stutter.tokenizer.tableParagraph

/** A picture that comes before block number [block]. [source] is relative to the content document. */
internal class ImageReference(val block: Int, val source: String)

/** Text of one content document. [anchors] maps element ids to the index of the block they start. */
internal class ExtractedSection(
    val blocks: List<String>,
    val images: List<ImageReference>,
    val anchors: Map<String, Int>,
    val firstHeading: String?,
)

/** Emits every text block of a content document exactly once, in reading order. */
internal object EpubTextExtractor {
    fun extract(document: Document): ExtractedSection {
        val collector = Collector()
        document.filter(collector)
        collector.flush()
        return ExtractedSection(collector.blocks, collector.images, collector.anchors, collector.firstHeading)
    }

    private class Collector : NodeFilter {
        val blocks = mutableListOf<String>()
        val images = mutableListOf<ImageReference>()
        val anchors = mutableMapOf<String, Int>()
        var firstHeading: String? = null
        private val buffer = StringBuilder()

        override fun head(node: Node, depth: Int): FilterResult {
            when (node) {
                is TextNode -> buffer.append(node.wholeText)
                is Element -> {
                    val name = node.localName()
                    if (name in BLOCKS) flush()
                    // Ids are recorded even on skipped elements: page markers are common link targets.
                    node.id().takeIf { it.isNotEmpty() }?.let { anchors.putIfAbsentCompat(it) }
                    if (name == "a") {
                        node.attr("name").takeIf { it.isNotEmpty() }?.let { anchors.putIfAbsentCompat(it) }
                    }
                    if (name == "svg") node.svgImages().forEach(::addImage)
                    if (name in SKIPPED || node.isNonReadingContent()) return FilterResult.SKIP_ENTIRELY
                    if (addStill(node, name)) return FilterResult.SKIP_ENTIRELY
                    if (name in SPACED) buffer.append(' ')
                    if (name == "img") {
                        val dropCap = node.dropCap()
                        if (dropCap.isEmpty()) addImage(node.attr("src")) else buffer.append(dropCap)
                    }
                }
            }
            return FilterResult.CONTINUE
        }

        override fun tail(node: Node, depth: Int): FilterResult {
            if (node is Element) {
                val name = node.localName()
                if (name in BLOCKS) {
                    val before = blocks.size
                    flush()
                    if (firstHeading == null && name in HEADINGS && blocks.size > before) {
                        firstHeading = blocks.last()
                    }
                } else if (name in SPACED) {
                    buffer.append(' ')
                }
            }
            return FilterResult.CONTINUE
        }

        /** Adds code or a table as one block. False when [element] is to be read like other text. */
        private fun addStill(element: Element, name: String): Boolean {
            val caption: String?
            val block: String
            when (name) {
                "pre" -> {
                    caption = null
                    block = codeParagraph(element.wholeText()) ?: return false
                }
                "table" -> {
                    val rows = element.dataRows() ?: return false
                    caption = element.firstDescendant("caption")?.let { normalize(it.text()) }?.ifEmpty { null }
                    block = tableParagraph(rows)
                }
                else -> return false
            }
            for (inner in element.allElements) {
                inner.id().takeIf { it.isNotEmpty() }?.let { anchors.putIfAbsentCompat(it) }
                if (inner.localName() == "img") addImage(inner.attr("src"))
            }
            caption?.let(blocks::add)
            blocks.add(block)
            return true
        }

        /** A picture inside a paragraph is shown before it, so that it does not cut a sentence. */
        private fun addImage(source: String) {
            if (source.isNotEmpty() && !source.startsWith("data:")) images.add(ImageReference(blocks.size, source))
        }

        fun flush() {
            val text = normalize(buffer)
            buffer.setLength(0)
            if (text.isNotEmpty()) blocks.add(text)
        }

        private fun MutableMap<String, Int>.putIfAbsentCompat(id: String) {
            if (id !in this) this[id] = blocks.size
        }
    }

    private fun Element.isNonReadingContent(): Boolean {
        if (hasAttr("hidden")) return true
        val types = (attr("epub:type") + " " + attr("role")).split(' ')
        if (types.any { it in SKIPPED_TYPES }) return true
        return classNames().any { it.lowercase() in SKIPPED_CLASSES }
    }

    /** Illustrated initials: `<img alt="M"/>r. Bennet`. Longer alt texts describe a picture. */
    private fun Element.dropCap(): String {
        val alt = attr("alt").trim()
        return alt.takeIf { it.length <= 2 && it.count(Char::isLetter) == 1 }.orEmpty()
    }

    private fun Element.firstDescendant(name: String): Element? = allElements.firstOrNull { it.localName() == name }

    /** Null for a table that only arranges a page: with one column, long texts or tables inside. */
    private fun Element.dataRows(): List<List<String>>? {
        if (attr("role") in LAYOUT_ROLES || allElements.count { it.localName() == "table" } > 1) return null
        val rows = allElements.asSequence().filter { it.localName() == "tr" }
            .map { row ->
                row.children().asSequence().filter { it.localName() in CELLS }.map { normalize(it.text()) }.toList()
            }
            .filter { row -> row.any { it.isNotEmpty() } }
            .toList()
        val isData = rows.size > 1 && rows.any { row -> row.count { it.isNotEmpty() } > 1 } &&
            rows.all { row -> row.all { it.length <= MAX_CELL_LENGTH } }
        return rows.takeIf { isData }
    }

    private fun Element.svgImages(): List<String> {
        if (isNonReadingContent()) return emptyList()
        return allElements.asSequence().filter { it.localName() == "image" }.map { it.linkedImage() }.toList()
    }

    private fun normalize(raw: CharSequence): String {
        val out = StringBuilder(raw.length)
        var pendingSpace = false
        for (char in raw) {
            when {
                // Soft hyphens and zero-width spaces would corrupt word lengths. ZWJ and ZWNJ stay:
                // they are meaningful in Persian and Indic scripts.
                char == '\u00AD' || char == '\u200B' || char == '\uFEFF' -> Unit
                char.isWhitespace() -> pendingSpace = out.isNotEmpty()
                else -> {
                    if (pendingSpace) out.append(' ')
                    pendingSpace = false
                    out.append(char)
                }
            }
        }
        return out.toString()
    }

    private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6", "hd", "doctitle")
    private val BLOCKS = HEADINGS + setOf(
        "html", "body", "p", "div", "section", "article", "aside", "main", "header", "footer", "nav",
        "figure", "figcaption", "blockquote", "pre", "ul", "ol", "li", "dl", "dt", "dd", "table",
        "caption", "thead", "tbody", "tfoot", "tr", "hr", "address", "center", "details", "summary",
        // DTBook
        "book", "frontmatter", "bodymatter", "rearmatter", "level", "level1", "level2", "level3",
        "level4", "level5", "level6", "docauthor", "poem", "linegroup", "sidebar", "prodnote", "list",
    )
    private val SPACED = setOf("br", "td", "th", "line")
    private val SKIPPED = setOf(
        "head", "script", "style", "noscript", "iframe", "svg", "audio", "video", "template",
        "rt", "rp", "pagenum", "noteref", "annotation", "annotation-xml",
    )
    private val CELLS = setOf("td", "th")
    private val LAYOUT_ROLES = setOf("presentation", "none")
    private const val MAX_CELL_LENGTH = 200
    private val SKIPPED_TYPES = setOf("pagebreak", "noteref", "doc-pagebreak", "doc-noteref")
    private val SKIPPED_CLASSES = setOf("pagenum", "pageno", "pagebreak")
}

/** What the `image` element of an SVG points to. */
internal fun Element.linkedImage(): String = attr("xlink:href").ifEmpty { attr("href") }

/** Tag name without its namespace prefix, so that `opf:item` and `item` are treated alike. */
internal fun Element.localName(): String = tagName().substringAfterLast(':').lowercase()
