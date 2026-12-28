package org.tomasino.stutter.textfile

import org.tomasino.stutter.library.ChapterContent
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** What the provider of a file says about it. Both parts can be missing or wrong. */
data class FileSource(val name: String?, val mimeType: String?)

enum class TextFormat { Plain, Markdown }

enum class TextFileError { NotText, NoReadableText, TooLarge }

sealed class TextFileResult {
    data class Success(val title: String?, val chapters: List<ChapterContent>) : TextFileResult()
    data class Error(val reason: TextFileError) : TextFileResult()
}

/**
 * Null when [source] is not a text file. The name comes first, because many providers report
 * Markdown as plain text or as unknown data.
 */
fun textFormatOf(source: FileSource): TextFormat? {
    val type = source.mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    return when (source.name?.substringAfterLast('.', "")?.lowercase()) {
        "md", "markdown" -> TextFormat.Markdown
        "txt", "text" -> TextFormat.Plain
        "epub" -> null
        else -> when {
            type == "text/markdown" || type == "text/x-markdown" -> TextFormat.Markdown
            type.startsWith("text/") -> TextFormat.Plain
            else -> null
        }
    }
}

/** @param maxFileBytes is far below the limit for books, because a text file can be a single chapter. */
class TextFileParser(private val maxFileBytes: Long = 5_000_000L) {

    /** Throws [IOException] when [file] cannot be read. */
    fun parse(file: File, name: String?, format: TextFormat): TextFileResult {
        if (file.length() > maxFileBytes) return TextFileResult.Error(TextFileError.TooLarge)
        val text = decode(file.readBytes()).replace("\r\n", "\n").replace('\r', '\n')
        if ('\u0000' in text) return TextFileResult.Error(TextFileError.NotText)

        val fileTitle = name?.let { it.substringBeforeLast('.').ifBlank { it } }?.trim()?.ifEmpty { null }
        val (title, chapters) = when (format) {
            TextFormat.Plain -> null to listOf(ChapterContent(null, text))
            TextFormat.Markdown -> MarkdownParser.parse(text).let { it.title to it.chapters }
        }
        if (chapters.all { it.text.isBlank() }) return TextFileResult.Error(TextFileError.NoReadableText)
        return TextFileResult.Success(title ?: fileTitle, chapters)
    }

    private fun decode(bytes: ByteArray): String = when {
        bytes.startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        bytes.startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> try {
            // Unlike String(), a new decoder reports malformed input.
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
    }

    private fun ByteArray.startsWith(vararg prefix: Int) =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it].toByte() }
}
