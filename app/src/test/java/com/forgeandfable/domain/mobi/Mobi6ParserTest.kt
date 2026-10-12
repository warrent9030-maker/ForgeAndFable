package com.forgeandfable.domain.mobi

import com.forgeandfable.domain.epub.EpubParseResult
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Mobi6ParserTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun parsesCompleteUncompressedMobiContainer() = runBlocking {
        val html = "<html><body><h1>The Pioneers</h1><p>It was near sunset.</p></body></html>"
        val mobi = temporaryFolder.newFile("book.mobi")
        mobi.writeBytes(minimalMobi(html.toByteArray()))

        val result = Mobi6Parser(temporaryFolder.root).parse(mobi.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        result as EpubParseResult.Success
        assertEquals(1, result.chapters.size)
        assertEquals("The Pioneers", result.chapters.single().title)
        assertTrue(result.chapters.single().html.contains("It was near sunset."))
        assertTrue(File(result.resourceDirectory).isDirectory)
    }

    @Test
    fun palmDocDecodesLiteralBytesAndRuns() {
        val compressed = byteArrayOf(3, 'A'.code.toByte(), 'B'.code.toByte(), 'C'.code.toByte(), 'D'.code.toByte())

        val decoded = Mobi6Parser.decompressPalmDoc(compressed)

        assertEquals("ABCD", decoded.toString(Charsets.US_ASCII))
    }

    @Test
    fun palmDocDecodesSpaceBytePair() {
        val decoded = Mobi6Parser.decompressPalmDoc(byteArrayOf(0xc1.toByte()))

        assertEquals(" A", decoded.toString(Charsets.US_ASCII))
    }

    @Test
    fun palmDocDecodesOverlappingBackReference() {
        val compressed = byteArrayOf(
            'a'.code.toByte(),
            'b'.code.toByte(),
            'c'.code.toByte(),
            0x80.toByte(),
            0x1b,
        )

        val decoded = Mobi6Parser.decompressPalmDoc(compressed)

        assertEquals("abcabcabc", decoded.toString(Charsets.US_ASCII))
    }

    @Test
    fun palmDocDecodesALongRunOfBackReferencesQuickly() {
        // One literal, then back-references that each repeat the previous ten
        // bytes at distance one. Decoding used to copy the whole output for
        // every byte written, which made a record like this take seconds.
        val references = 60_000
        val compressed = ByteArray(1 + references * 2)
        compressed[0] = 'a'.code.toByte()
        for (i in 0 until references) {
            compressed[1 + i * 2] = 0x80.toByte()
            compressed[2 + i * 2] = 0x0f // distance 1, length 10
        }

        val decoded = Mobi6Parser.decompressPalmDoc(compressed)

        assertEquals(1 + references * 10, decoded.size)
        assertTrue(decoded.all { it == 'a'.code.toByte() })
    }

    @Test
    fun palmDocRejectsInvalidBackReference() {
        assertThrows(IllegalArgumentException::class.java) {
            Mobi6Parser.decompressPalmDoc(byteArrayOf(0x80.toByte(), 0x08))
        }
    }

    @Test
    fun stripsVariableLengthTrailingEntry() {
        val record = byteArrayOf('A'.code.toByte(), 'X'.code.toByte(), 0x82.toByte())

        val end = Mobi6Parser.stripTrailingData(record, 0, record.size, extraDataFlags = 0x0002)

        assertEquals(1, end)
        assertArrayEquals(byteArrayOf('A'.code.toByte()), record.copyOfRange(0, end))
    }

    @Test
    fun stripsMultibyteOverlapEntry() {
        val record = byteArrayOf('A'.code.toByte(), 'X'.code.toByte(), 0x01)

        val end = Mobi6Parser.stripTrailingData(record, 0, record.size, extraDataFlags = 0x0001)

        assertEquals(1, end)
    }

    private fun minimalMobi(text: ByteArray): ByteArray {
        val record0Offset = 96
        val record0Size = 244
        val textOffset = record0Offset + record0Size
        val bytes = ByteArray(textOffset + text.size)
        "BOOKMOBI".toByteArray().copyInto(bytes, destinationOffset = 60)
        putU16(bytes, 76, 2)
        putU32(bytes, 78, record0Offset)
        putU32(bytes, 86, textOffset)
        putU16(bytes, record0Offset, 1)
        putU32(bytes, record0Offset + 4, text.size)
        putU16(bytes, record0Offset + 8, 1)
        putU16(bytes, record0Offset + 10, 4096)
        putU16(bytes, record0Offset + 12, 0)
        "MOBI".toByteArray().copyInto(bytes, destinationOffset = record0Offset + 16)
        putU32(bytes, record0Offset + 20, 228)
        putU32(bytes, record0Offset + 24, 2)
        putU32(bytes, record0Offset + 28, 65001)
        text.copyInto(bytes, destinationOffset = textOffset)
        return bytes
    }

    private fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private fun putU32(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }
}
