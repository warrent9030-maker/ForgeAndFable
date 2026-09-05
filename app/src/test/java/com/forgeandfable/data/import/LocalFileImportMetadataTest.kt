package com.forgeandfable.data.localimport

import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalFileImportMetadataTest {
    @Test
    fun supportedExtensionMappingCoversBetaImportFormats() {
        assertEquals(MediaFormat.EPUB, LocalFileImportMetadata.inferFormat("Book.epub", null))
        assertEquals(MediaFormat.PDF, LocalFileImportMetadata.inferFormat("Book.pdf", null))
        assertEquals(MediaFormat.M4B, LocalFileImportMetadata.inferFormat("Book.m4b", null))
        assertEquals(MediaFormat.MP3, LocalFileImportMetadata.inferFormat("Book.mp3", null))
        assertEquals(MediaFormat.M4A, LocalFileImportMetadata.inferFormat("Book.m4a", null))
        assertEquals(MediaFormat.AAC, LocalFileImportMetadata.inferFormat("Book.aac", null))
        assertEquals(MediaFormat.OGG, LocalFileImportMetadata.inferFormat("Book.ogg", null))
        assertEquals(MediaFormat.FLAC, LocalFileImportMetadata.inferFormat("Book.flac", null))
        assertNull(LocalFileImportMetadata.inferFormat("Book.txt", null))
    }

    @Test
    fun mediaTypeMappingSeparatesEbooksAndAudiobooks() {
        assertEquals(MediaType.EBOOK, LocalFileImportMetadata.mediaTypeFor(MediaFormat.EPUB))
        assertEquals(MediaType.EBOOK, LocalFileImportMetadata.mediaTypeFor(MediaFormat.PDF))
        assertEquals(MediaType.AUDIOBOOK, LocalFileImportMetadata.mediaTypeFor(MediaFormat.FLAC))
    }

    @Test
    fun filenameMetadataParsesCommonTitleAuthorForms() {
        assertEquals(
            "The Hobbit" to "J.R.R. Tolkien",
            LocalFileImportMetadata.parseTitleAndAuthor("J.R.R. Tolkien - The Hobbit.m4b"),
        )
        assertEquals(
            "The Left Hand of Darkness" to "Ursula K. Le Guin",
            LocalFileImportMetadata.parseTitleAndAuthor("The Left Hand of Darkness by Ursula K. Le Guin.epub"),
        )
    }

    @Test
    fun groupedAudioPartsShareANaturalKey() {
        val first = LocalFileImportMetadata.groupKeyForAudio("The Book - Part 001.mp3")
        val second = LocalFileImportMetadata.groupKeyForAudio("The Book - Part 002.mp3")
        val other = LocalFileImportMetadata.groupKeyForAudio("Another Book - Part 001.mp3")

        assertEquals(first, second)
        assertNotEquals(first, other)
    }

    @Test
    fun duplicateSourceIdsAreStableForEqualHashes() {
        assertEquals(
            LocalFileImportMetadata.sourceIdForHash("abc123"),
            LocalFileImportMetadata.sourceIdForHash("abc123"),
        )
        assertEquals(
            LocalFileImportMetadata.sourceIdForHashes(listOf("b", "a")),
            LocalFileImportMetadata.sourceIdForHashes(listOf("a", "b")),
        )
    }

    @Test
    fun epubPackageMetadataUsesDublinCoreFields() {
        val file = File.createTempFile("metadata", ".epub")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write("<container><rootfiles><rootfile full-path=\"OEBPS/content.opf\"/></rootfiles></container>".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zip.write("<package xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><metadata><dc:title>Forge QA Reader Test</dc:title><dc:creator>Forge QA</dc:creator></metadata></package>".toByteArray())
                zip.closeEntry()
            }
            assertEquals("Forge QA Reader Test", EpubMetadataReader.read(file).title)
            assertEquals("Forge QA", EpubMetadataReader.read(file).author)
        } finally {
            file.delete()
        }
    }
}
