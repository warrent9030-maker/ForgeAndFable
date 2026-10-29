package com.forgeandfable.data.localimport

import com.forgeandfable.domain.epub.EpubLibParser
import com.forgeandfable.domain.model.MediaFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Lens ux-2026-10-27-1: imported ebooks are named from their own metadata
 * and keep their cover; the filename is only the fallback.
 */
class EbookImportMetadataTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val parser = EpubLibParser()

    @Test
    fun epubGivesTitleAuthorAndCover() {
        val metadata = ebookMetadata(epub(withCover = true), MediaFormat.EPUB, parser)

        assertEquals("Alice's Adventures in Wonderland", metadata?.title)
        assertEquals("Lewis Carroll", metadata?.author)
        assertArrayEquals(JPEG, metadata?.art)
        assertEquals(MediaFormat.EPUB, metadata?.format)
    }

    @Test
    fun azw3AndMobiGiveTitleAndAuthor() {
        listOf("kf8-sample.azw3" to MediaFormat.AZW3, "kf8-joint.mobi" to MediaFormat.MOBI).forEach { (name, format) ->
            val metadata = ebookMetadata(fixture(name), format, parser)

            assertEquals(name, "Forge Fixture", metadata?.title)
            assertEquals(name, "Test Author", metadata?.author)
        }
    }

    @Test
    fun pdfGivesItsDocumentInfo() {
        val pdf = temp.newFile("lens test 12p.pdf").apply {
            writeText("%PDF-1.4\ntrailer\n<< /Root 1 0 R /Info << /Title (Test PDF) /Author (Lens) >> >>\n%%EOF\n")
        }

        val metadata = ebookMetadata(pdf, MediaFormat.PDF, parser)

        assertEquals("Test PDF", metadata?.title)
        assertEquals("Lens", metadata?.author)
    }

    @Test
    fun filesWithoutMetadataFallBackToTheFilename() {
        val bare = temp.newFile("bare.pdf").apply { writeText("%PDF-1.4\ntrailer\n<< /Root 1 0 R >>\n%%EOF\n") }

        assertNull(ebookMetadata(bare, MediaFormat.PDF, parser))
        assertNull(ebookMetadata(epub(withMetadata = false), MediaFormat.EPUB, parser))
        assertNull(ebookMetadata(temp.newFile("junk.azw3").apply { writeText("junk") }, MediaFormat.AZW3, parser))
    }

    @Test
    fun anEmbeddedCoverIsSavedAsALocalArtworkFileAndCanBeDiscarded() {
        val artwork = temp.newFolder("artwork")

        val url = saveImportedCover(JPEG, artwork)

        assertTrue(url!!.startsWith("file://"))
        val saved = File(url.removePrefix("file://"))
        assertEquals(artwork.canonicalFile, saved.parentFile.canonicalFile)
        assertTrue(saved.name.endsWith(".jpg"))
        assertArrayEquals(JPEG, saved.readBytes())

        deleteImportedCover(url, artwork)
        assertFalse(saved.exists())
    }

    @Test
    fun notAnImageIsNotSavedAndOtherFilesAreNeverDeleted() {
        val artwork = temp.newFolder("artwork")
        val picked = File(artwork, "cover-7-123.jpg").apply { writeBytes(JPEG) }
        val outside = temp.newFile("import-elsewhere.jpg").apply { writeBytes(JPEG) }

        assertNull(saveImportedCover("<html>".toByteArray(), artwork))
        assertNull(saveImportedCover(null, artwork))
        deleteImportedCover("file://${picked.absolutePath}", artwork)
        deleteImportedCover("file://${outside.absolutePath}", artwork)
        deleteImportedCover("https://example.com/import-x.jpg", artwork)

        assertTrue(picked.exists())
        assertTrue(outside.exists())
    }

    private fun fixture(name: String): File {
        val bytes = requireNotNull(javaClass.getResourceAsStream("/mobi/$name")) { "missing fixture $name" }
            .use { it.readBytes() }
        return temp.newFile(name).apply { writeBytes(bytes) }
    }

    private fun epub(withMetadata: Boolean = true, withCover: Boolean = false): File {
        val file = temp.newFile("alice pg11-${System.nanoTime()}.epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put(
                "META-INF/container.xml",
                """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>""".toByteArray(),
            )
            val metadata = if (withMetadata) {
                "<dc:title>Alice's Adventures in Wonderland</dc:title><dc:creator>Lewis Carroll</dc:creator>"
            } else {
                ""
            }
            val manifest = if (withCover) {
                """<item id="c" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/>"""
            } else {
                ""
            }
            put(
                "OEBPS/content.opf",
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">$metadata</metadata>
                  <manifest>$manifest</manifest><spine/>
                </package>""".toByteArray(),
            )
            if (withCover) put("OEBPS/cover.jpg", JPEG)
        }
        return file
    }

    private companion object {
        val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 4, 2)
    }
}
