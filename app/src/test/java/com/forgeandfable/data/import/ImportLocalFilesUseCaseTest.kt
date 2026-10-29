package com.forgeandfable.data.localimport

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.metadata.AudioFileMetadata
import com.forgeandfable.data.repository.TorBoxAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Covers [repairLibraryItem] in isolation: the mapping used when re-importing a local file
 * lands on an existing library row that has no file on disk (a stub most commonly left behind
 * by a backup restore, since backups never carry local files). The full [ImportLocalFilesUseCase]
 * flow that decides *when* to repair vs. treat as a duplicate isn't covered here because it
 * requires a real Room database and content:// URIs — see the manual restore/re-import
 * verification instead.
 */
class ImportLocalFilesUseCaseTest {
    @Test
    fun repairAttachesNewFileToFilelessStubAndKeepsStubIdentity() {
        val stub = stubEntity(id = 42L, sourceId = "hash-1")
        val imported = importedItem(sourceId = "hash-1", copiedPaths = listOf("/storage/books/book.epub"))

        val repaired = repairLibraryItem(stub, imported)

        assertEquals(42L, repaired.id)
        assertEquals("hash-1", repaired.sourceId)
        assertEquals(ContentSource.LOCAL, repaired.source)
        assertEquals("/storage/books/book.epub", repaired.localFilePath)
        assertEquals(DownloadStatus.DOWNLOADED, repaired.downloadStatus)
        assertNull(repaired.downloadError)
    }

    @Test
    fun repairEncodesMultiPartAudioPathsAndDurations() {
        val stub = stubEntity(id = 7L, sourceId = "hash-2", mediaType = MediaType.AUDIOBOOK)
        val imported = importedItem(
            sourceId = "hash-2",
            copiedPaths = listOf("/storage/books/part1.mp3", "/storage/books/part2.mp3"),
            perFileMetadata = listOf(
                AudioFileMetadata(durationMs = 1_000L),
                AudioFileMetadata(durationMs = 2_000L),
            ),
        )

        val repaired = repairLibraryItem(stub, imported)

        assertEquals(
            TorBoxAudioParts.encodeLocalPaths(imported.copiedPaths),
            repaired.localPartPaths,
        )
        assertEquals(
            TorBoxAudioParts.encodeLocalDurations(listOf(1_000L, 2_000L)),
            repaired.localPartDurationsMs,
        )
        assertEquals(3_000L, repaired.durationMs)
    }

    @Test
    fun repairFallsBackToExistingDurationWhenImportedHasNone() {
        val stub = stubEntity(id = 1L, sourceId = "hash-3").copy(durationMs = 5_000L)
        val imported = importedItem(sourceId = "hash-3", copiedPaths = listOf("/storage/books/book.epub"))

        val repaired = repairLibraryItem(stub, imported)

        assertEquals(5_000L, repaired.durationMs)
    }

    @Test
    fun repairTakesTheFilesCoverOnlyWhenTheStubHasNone() {
        val imported = importedItem(sourceId = "hash-4", copiedPaths = listOf("/b.epub")).copy(coverUrl = "file:///art/import-1.jpg")

        assertEquals("file:///art/import-1.jpg", repairLibraryItem(stubEntity(1L, "hash-4"), imported).coverUrl)
        assertEquals(
            "https://covers/kept.jpg",
            repairLibraryItem(stubEntity(1L, "hash-4").copy(coverUrl = "https://covers/kept.jpg"), imported).coverUrl,
        )
    }

    private fun stubEntity(
        id: Long,
        sourceId: String,
        mediaType: MediaType = MediaType.EBOOK,
    ): LibraryItemEntity = LibraryItemEntity(
        id = id,
        title = "Restored Book",
        author = "Author",
        mediaType = mediaType,
        format = MediaFormat.EPUB,
        source = ContentSource.LOCAL,
        sourceId = sourceId,
        localFilePath = null,
        downloadStatus = DownloadStatus.NONE,
    )

    private fun importedItem(
        sourceId: String,
        copiedPaths: List<String>,
        perFileMetadata: List<AudioFileMetadata> = emptyList(),
    ): ImportedLibraryItem = ImportedLibraryItem(
        title = "Restored Book",
        author = "Author",
        mediaType = if (perFileMetadata.isEmpty()) MediaType.EBOOK else MediaType.AUDIOBOOK,
        format = MediaFormat.EPUB,
        copiedPaths = copiedPaths,
        sizeBytes = 1_234L,
        sourceId = sourceId,
        perFileMetadata = perFileMetadata,
    )
}
