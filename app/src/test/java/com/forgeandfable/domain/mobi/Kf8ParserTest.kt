package com.forgeandfable.domain.mobi

import com.forgeandfable.domain.epub.EpubParseResult
import com.forgeandfable.domain.epub.EpubTocEntry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Real KF8 files made by Calibre 9.17 from a small EPUB; see
 * `src/test/resources/mobi/make_kf8_fixtures.py`. Three chapters, the second
 * long enough to be split into several KF8 fragments, a nested table of
 * contents and one PNG image.
 */
class Kf8ParserTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun fixture(name: String, patch: (ByteArray) -> Unit = {}): File {
        val bytes = requireNotNull(javaClass.getResourceAsStream("/mobi/$name")) { "missing fixture $name" }
            .use { it.readBytes() }
        patch(bytes)
        return temporaryFolder.newFile(name).apply { writeBytes(bytes) }
    }

    private fun parse(file: File): EpubParseResult = runBlocking {
        Mobi6Parser(temporaryFolder.newFolder()).parse(file.absolutePath)
    }

    private fun success(result: EpubParseResult): EpubParseResult.Success {
        assertTrue("expected success, got $result", result is EpubParseResult.Success)
        return result as EpubParseResult.Success
    }

    @Test
    fun azw3OpensAsChaptersWithTitlesFromItsContents() {
        val book = success(parse(fixture("kf8-sample.azw3")))

        assertEquals(
            listOf("Chapter One: The Forge", "Chapter Two: The Long Night", "Chapter Three: The Fable"),
            book.chapters.map { it.title },
        )
        assertEquals(
            listOf(
                EpubTocEntry("Chapter One: The Forge", 0, depth = 0),
                EpubTocEntry("The Bellows", 0, depth = 1),
                EpubTocEntry("Chapter Two: The Long Night", 1, depth = 0),
                EpubTocEntry("Chapter Three: The Fable", 2, depth = 0),
            ),
            book.toc,
        )
    }

    /** The long chapter is stored as several fragments; all of them must come back, in order. */
    @Test
    fun fragmentsReassembleIntoCompleteWellFormedParts() {
        val book = success(parse(fixture("kf8-sample.azw3")))
        val long = book.chapters[1].html

        val paragraphs = Regex("""Paragraph (\d+) of the long chapter""").findAll(long).map { it.groupValues[1].toInt() }.toList()
        assertEquals((1..240).toList(), paragraphs)
        assertTrue(long.contains("café au lait") && long.contains("naïve"))
        book.chapters.forEach { chapter ->
            assertTrue(chapter.html.contains("<body"))
            assertTrue(chapter.html.trimEnd().endsWith("</html>"))
        }
        assertTrue(book.chapters[0].html.contains("sparks write the opening line"))
        assertTrue(book.chapters[2].html.contains("closes the book quietly"))
    }

    @Test
    fun imagesAreWrittenBesideThePartsAndLinked() {
        val book = success(parse(fixture("kf8-sample.azw3")))
        val first = book.chapters[0].html

        assertFalse(book.chapters.any { it.html.contains("kindle:embed") })
        val src = Regex("""<img[^>]*src="([^"]+)"""").find(first)?.groupValues?.get(1)
        assertEquals("images/kf8-0001.png", src)
        val image = File(book.resourceDirectory, src!!)
        assertTrue(image.isFile)
        assertEquals(0x89.toByte(), image.readBytes().first())
        assertTrue(book.resourceBaseUrl.startsWith("file:"))
    }

    /** A joint .mobi carries MOBI6 and KF8 copies; the KF8 one, with its chapters, is the one read. */
    @Test
    fun jointMobiIsReadFromItsKf8Part() {
        val book = success(parse(fixture("kf8-joint.mobi")))

        assertEquals(3, book.chapters.size)
        assertEquals("Chapter Two: The Long Night", book.chapters[1].title)
        assertTrue(book.chapters[1].html.contains("Paragraph 240 of the long chapter"))
        assertTrue(File(book.resourceDirectory, "images/kf8-0001.png").isFile || book.chapters[0].html.contains("<img"))
    }

    @Test
    fun drmFlaggedAzw3FailsWithAClearMessage() {
        // Encryption type sits at offset 12 of the first record.
        val result = parse(fixture("kf8-sample.azw3") { bytes -> bytes[recordOffset(bytes, 0) + 13] = 2 })

        assertTrue(result is EpubParseResult.Error)
        assertTrue((result as EpubParseResult.Error).message.contains("DRM-protected"))
    }

    @Test
    fun drmFlagOnTheKf8HeaderOfAJointMobiIsAlsoRefused() {
        val result = parse(
            fixture("kf8-joint.mobi") { bytes ->
                bytes[recordOffset(bytes, JOINT_KF8_HEADER_RECORD) + 13] = 2
            },
        )

        assertTrue(result is EpubParseResult.Error)
        assertTrue((result as EpubParseResult.Error).message.contains("DRM-protected"))
    }

    @Test
    fun huffDicCompressionIsReportedNotMisread() {
        val result = parse(
            fixture("kf8-sample.azw3") { bytes ->
                val record0 = recordOffset(bytes, 0)
                bytes[record0] = 0x44 // 17480 = 'DH'
                bytes[record0 + 1] = 0x48
            },
        )

        assertTrue(result is EpubParseResult.Error)
        assertTrue((result as EpubParseResult.Error).message.contains("HuffDic"))
    }

    @Test
    fun embedNumbersUseKindleBase32() {
        assertEquals(1, Kf8Reader.decodeBase32("0001"))
        assertEquals(31, Kf8Reader.decodeBase32("000V"))
        assertEquals(32, Kf8Reader.decodeBase32("0010"))
        assertEquals(null, Kf8Reader.decodeBase32("00W1"))
    }

    @Test
    fun forwardVarIntStopsAtTheFlaggedByte() {
        val bytes = byteArrayOf(0x01, 0x81.toByte(), 0x7f)

        assertEquals(129 to 2, Kf8Reader.forwardVarInt(bytes, 0, bytes.size))
    }

    private fun recordOffset(bytes: ByteArray, index: Int): Int {
        val at = 78 + index * 8
        return ((bytes[at].toInt() and 0xff) shl 24) or ((bytes[at + 1].toInt() and 0xff) shl 16) or
            ((bytes[at + 2].toInt() and 0xff) shl 8) or (bytes[at + 3].toInt() and 0xff)
    }

    private companion object {
        /** EXTH 121 in kf8-joint.mobi. */
        const val JOINT_KF8_HEADER_RECORD = 20
    }
}
