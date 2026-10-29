package com.forgeandfable.domain.epub

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** WAR-50: imported EPUBs were named from the filename instead of the OPF. */
class EpubBookInfoTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun gutenbergStylePackageGivesTitleAndAuthor() {
        val file = epub(
            "pg1342-images-3.epub",
            metadata = """
                <dc:title>Pride and Prejudice</dc:title>
                <dc:creator opf:file-as="Austen, Jane" opf:role="aut">Jane Austen</dc:creator>
                <dc:language>en</dc:language>
            """,
        )

        assertEquals(
            EpubBookInfo(title = "Pride and Prejudice", author = "Jane Austen"),
            EpubLibParser().readBookInfo(file),
        )
    }

    @Test
    fun authorsArePreferredOverOtherCreatorsAndWhitespaceIsTidied() {
        val file = epub(
            "book.epub",
            metadata = """
                <dc:title>
                    The   Annotated
                    Alice
                </dc:title>
                <dc:creator opf:role="ill">John Tenniel</dc:creator>
                <dc:creator opf:role="aut">Lewis Carroll</dc:creator>
            """,
        )

        assertEquals(
            EpubBookInfo(title = "The Annotated Alice", author = "Lewis Carroll"),
            EpubLibParser().readBookInfo(file),
        )
    }

    @Test
    fun creatorsWithoutRolesAreAllAuthors() {
        val file = epub(
            "pair.epub",
            metadata = """
                <dc:title>Good Omens</dc:title>
                <dc:creator>Terry Pratchett</dc:creator>
                <dc:creator>Neil Gaiman</dc:creator>
            """,
        )

        assertEquals("Terry Pratchett, Neil Gaiman", EpubLibParser().readBookInfo(file)?.author)
    }

    @Test
    fun corruptFileGivesNullSoTheFilenameIsUsed() {
        val file = temp.newFile("broken.epub").apply { writeText("not a zip") }

        assertNull(EpubLibParser().readBookInfo(file))
    }

    @Test
    fun packageWithoutMetadataGivesNothing() {
        val info = EpubLibParser().readBookInfo(epub("bare.epub", metadata = ""))

        assertEquals(EpubBookInfo(title = null, author = null), info)
    }

    @Test
    fun epub3CoverImageIsRead() {
        val file = epub(
            "cover3.epub",
            metadata = "<dc:title>Alice</dc:title>",
            manifest = """<item id="c" href="images/cover%20art.jpg" media-type="image/jpeg" properties="cover-image"/>""",
            files = mapOf("OEBPS/images/cover art.jpg" to JPEG),
        )

        assertArrayEquals(JPEG, EpubLibParser().readBookInfo(file)?.cover)
    }

    @Test
    fun epub2CoverMetaIsRead() {
        val file = epub(
            "cover2.epub",
            metadata = """<dc:title>Alice</dc:title><meta name="cover" content="cov"/>""",
            manifest = """<item id="cov" href="../cover.jpg" media-type="image/jpeg"/>""",
            files = mapOf("cover.jpg" to JPEG),
        )

        assertArrayEquals(JPEG, EpubLibParser().readBookInfo(file)?.cover)
    }

    @Test
    fun aCoverThatIsNotAnImageOrIsMissingIsSkipped() {
        val file = epub(
            "nocover.epub",
            metadata = """<dc:title>Alice</dc:title><meta name="cover" content="page"/>""",
            manifest = """<item id="page" href="cover.xhtml" media-type="application/xhtml+xml"/>
                <item id="gone" href="gone.jpg" media-type="image/jpeg" properties="cover-image"/>""",
        )

        val info = EpubLibParser().readBookInfo(file)
        assertEquals("Alice", info?.title)
        assertNull(info?.cover)
    }

    private fun epub(
        name: String,
        metadata: String,
        manifest: String = "",
        files: Map<String, ByteArray> = emptyMap(),
    ): File {
        val file = temp.newFile(name)
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.put(
                "META-INF/container.xml",
                """<?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>""",
            )
            zip.put(
                "OEBPS/content.opf",
                """<?xml version="1.0"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
                    $metadata
                  </metadata>
                  <manifest>$manifest</manifest>
                  <spine/>
                </package>""",
            )
            files.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    private companion object {
        val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
    }

    private fun ZipOutputStream.put(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.trimIndent().toByteArray())
        closeEntry()
    }
}
