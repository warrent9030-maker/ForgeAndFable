package com.forgeandfable.ui.model

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryItemDisplayStateTest {

    @Test
    fun unsavedCatalogItemIsNotInLibraryAndNotDownloaded() {
        val item = item(id = 0L)

        assertFalse(item.isSavedInLibrary())
        assertFalse(item.isDownloadedToDevice())
        assertEquals("Add to Library", item.libraryActionLabel())
        assertEquals("Not downloaded", item.downloadStateLabel())
        assertEquals("Not downloaded", item.libraryGridDownloadBadgeLabel())
    }

    @Test
    fun savedMetadataOnlyItemIsInLibraryButNotDownloaded() {
        val item = item(id = 42L, downloadStatus = DownloadStatus.NONE, localFilePath = null)

        assertTrue(item.isSavedInLibrary())
        assertFalse(item.isDownloadedToDevice())
        assertEquals("In Library", item.libraryActionLabel())
        assertEquals("Not downloaded", item.downloadStateLabel())
        assertEquals("Not downloaded", item.libraryGridDownloadBadgeLabel())
    }

    @Test
    fun localFileMeansDownloadedEvenIfStatusIsStale() {
        val item = item(
            id = 42L,
            downloadStatus = DownloadStatus.NONE,
            localFilePath = "/storage/book.m4b",
        )

        assertTrue(item.isDownloadedToDevice())
        assertEquals("Downloaded", item.downloadStateLabel())
        assertEquals("Downloaded", item.libraryGridDownloadBadgeLabel())
    }

    @Test
    fun activeDownloadStatesHaveReadableLabels() {
        assertEquals("Waiting", item(downloadStatus = DownloadStatus.QUEUED).downloadStateLabel())
        assertEquals("Waiting", item(downloadStatus = DownloadStatus.WAITING).libraryGridDownloadBadgeLabel())
        assertEquals("Downloading 42%", item(downloadStatus = DownloadStatus.DOWNLOADING).downloadStateLabel(0.42f))
        assertEquals("Ready to download", item(downloadStatus = DownloadStatus.READY).downloadStateLabel())
        assertEquals("Download failed", item(downloadStatus = DownloadStatus.FAILED).libraryGridDownloadBadgeLabel())
    }

    private fun item(
        id: Long = 0L,
        downloadStatus: DownloadStatus = DownloadStatus.NONE,
        localFilePath: String? = null,
    ) = LibraryItemEntity(
        id = id,
        title = "Book",
        author = "Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.OPEN_LIBRARY,
        sourceId = "book-1",
        localFilePath = localFilePath,
        downloadStatus = downloadStatus,
    )
}
