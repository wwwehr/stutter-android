package org.tomasino.stutter.textfile

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset

class TextFileParserTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun parse(bytes: ByteArray, name: String? = "My notes.v2.txt", maxBytes: Long = 1_000): TextFileResult {
        val file = folder.newFile().apply { writeBytes(bytes) }
        return TextFileParser(maxBytes).parse(file, name, TextFormat.Plain)
    }

    private fun text(bytes: ByteArray) = (parse(bytes) as TextFileResult.Success).chapters.single().text
    private fun error(result: TextFileResult) = (result as TextFileResult.Error).reason
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun commonEncodingsAreRecognized() {
        val expected = "Café “déjà”"
        assertEquals(expected, text(expected.toByteArray()))
        assertEquals(expected, text(bytes(0xEF, 0xBB, 0xBF) + expected.toByteArray()))
        assertEquals(expected, text(bytes(0xFF, 0xFE) + expected.toByteArray(Charsets.UTF_16LE)))
        assertEquals(expected, text(bytes(0xFE, 0xFF) + expected.toByteArray(Charsets.UTF_16BE)))
        assertEquals(expected, text(expected.toByteArray(Charset.forName("windows-1252"))))
    }

    @Test
    fun lineEndingsAreUnified() = assertEquals("a\n\nb\nc", text("a\r\n\r\nb\rc".toByteArray()))

    @Test
    fun plainTextKeepsItsSymbolsAndTakesTheFileNameAsTitle() {
        val result = parse("# not *Markdown*".toByteArray()) as TextFileResult.Success
        assertEquals("My notes.v2", result.title)
        assertEquals("# not *Markdown*", result.chapters.single().text)
        assertEquals(null, (parse("a".toByteArray(), name = null) as TextFileResult.Success).title)
    }

    @Test
    fun unreadableFilesReportWhy() {
        assertEquals(TextFileError.NoReadableText, error(parse(ByteArray(0))))
        assertEquals(TextFileError.NoReadableText, error(parse(" \n\t".toByteArray())))
        assertEquals(TextFileError.NotText, error(parse(bytes(0x50, 0x4B, 0x03, 0x00, 0xFF))))
        assertEquals(TextFileError.TooLarge, error(parse(ByteArray(11) { 'a'.code.toByte() }, maxBytes = 10)))
    }

    @Test
    fun nameDecidesTheFormatBeforeTheType() {
        fun format(name: String?, type: String?) = textFormatOf(FileSource(name, type))
        assertEquals(TextFormat.Markdown, format("a.MD", "text/plain"))
        assertEquals(TextFormat.Markdown, format("a.markdown", "application/octet-stream"))
        assertEquals(TextFormat.Plain, format("a.txt", null))
        assertEquals(TextFormat.Markdown, format(null, "text/markdown; charset=utf-8"))
        assertEquals(TextFormat.Plain, format("README", "text/plain"))
        assertEquals(null, format("a.epub", "text/plain"))
        assertEquals(null, format("a.bin", "application/octet-stream"))
        assertEquals(null, format(null, null))
    }
}
