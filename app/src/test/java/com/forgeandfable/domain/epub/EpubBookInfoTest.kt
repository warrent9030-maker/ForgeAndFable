package com.forgeandfable.domain.epub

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

    private fun epub(name: String, metadata: String): File {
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
                  <manifest/>
                  <spine/>
                </package>""",
            )
        }
        return file
    }

    private fun ZipOutputStream.put(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.trimIndent().toByteArray())
        closeEntry()
    }
}
