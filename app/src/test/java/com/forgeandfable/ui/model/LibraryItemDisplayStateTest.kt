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
        assertEquals("Add & Download", item.libraryActionLabel())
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
        assertEquals("Paused 42%", item(downloadStatus = DownloadStatus.PAUSED).downloadStateLabel(0.42f))
        assertEquals("Paused", item(downloadStatus = DownloadStatus.PAUSED).libraryGridDownloadBadgeLabel())
        assertEquals("Ready to download", item(downloadStatus = DownloadStatus.READY).downloadStateLabel())
        assertEquals("Download failed", item(downloadStatus = DownloadStatus.FAILED).libraryGridDownloadBadgeLabel())
    }

    @Test
    fun seriesDownloadBadgeStateTreatsAllLocalItemsAsDownloaded() {
        val state = listOf(
            item(localFilePath = "/storage/book-1.m4b"),
            item(downloadStatus = DownloadStatus.DOWNLOADED),
        ).librarySeriesDownloadBadgeState()

        assertEquals(LibrarySeriesDownloadBadgeKind.Downloaded, state.kind)
        assertEquals(2, state.downloadedCount)
        assertEquals(2, state.totalCount)
        assertEquals("All 2 books downloaded", state.label)
    }

    @Test
    fun seriesDownloadBadgeStateReportsPartialDownloadedCount() {
        val state = listOf(
            item(downloadStatus = DownloadStatus.DOWNLOADED),
            item(downloadStatus = DownloadStatus.READY),
            item(downloadStatus = DownloadStatus.NONE),
        ).librarySeriesDownloadBadgeState()

        assertEquals(LibrarySeriesDownloadBadgeKind.Partial, state.kind)
        assertEquals(1, state.downloadedCount)
        assertEquals(3, state.totalCount)
        assertEquals("1 of 3 books downloaded", state.label)
    }

    @Test
    fun seriesDownloadBadgeStateUsesHighestPriorityActiveMemberWhenNoneDownloaded() {
        val state = listOf(
            item(downloadStatus = DownloadStatus.FAILED),
            item(downloadStatus = DownloadStatus.QUEUED),
            item(downloadStatus = DownloadStatus.DOWNLOADING),
            item(downloadStatus = DownloadStatus.READY),
        ).librarySeriesDownloadBadgeState()

        assertEquals(LibrarySeriesDownloadBadgeKind.Downloading, state.kind)
        assertEquals(0, state.downloadedCount)
        assertEquals(4, state.totalCount)
        assertEquals("Downloading", state.label)
    }

    @Test
    fun seriesDownloadBadgeStateFallsBackThroughReadyWaitingFailedAndNeutralStates() {
        assertEquals(
            LibrarySeriesDownloadBadgeKind.Downloading,
            listOf(item(downloadStatus = DownloadStatus.PAUSED), item(downloadStatus = DownloadStatus.DOWNLOADING))
                .librarySeriesDownloadBadgeState()
                .kind,
        )
        assertEquals(
            LibrarySeriesDownloadBadgeKind.Paused,
            listOf(item(downloadStatus = DownloadStatus.FAILED), item(downloadStatus = DownloadStatus.PAUSED))
                .librarySeriesDownloadBadgeState()
                .kind,
        )
        assertEquals(
            LibrarySeriesDownloadBadgeKind.Ready,
            listOf(item(downloadStatus = DownloadStatus.FAILED), item(downloadStatus = DownloadStatus.READY))
                .librarySeriesDownloadBadgeState()
                .kind,
        )
        assertEquals(
            LibrarySeriesDownloadBadgeKind.Waiting,
            listOf(item(downloadStatus = DownloadStatus.FAILED), item(downloadStatus = DownloadStatus.WAITING))
                .librarySeriesDownloadBadgeState()
                .kind,
        )
        assertEquals(
            LibrarySeriesDownloadBadgeKind.Failed,
            listOf(item(downloadStatus = DownloadStatus.FAILED), item(downloadStatus = DownloadStatus.NONE))
                .librarySeriesDownloadBadgeState()
                .kind,
        )
        assertEquals(
            LibrarySeriesDownloadBadgeKind.NotDownloaded,
            listOf(item(downloadStatus = DownloadStatus.NONE))
                .librarySeriesDownloadBadgeState()
                .kind,
        )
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
