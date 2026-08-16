package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadPercentTest {
    @Test fun reportsWholePercentWhileDownloading() {
        assertEquals(64, downloadPercentOrNull(item(DownloadStatus.DOWNLOADING, 0.6412f)))
        assertEquals(1, downloadPercentOrNull(item(DownloadStatus.DOWNLOADING, 0.01f)))
        assertEquals(100, downloadPercentOrNull(item(DownloadStatus.DOWNLOADING, 1f)))
    }

    @Test fun roundsDownSoAPartialTransferNeverReadsAsComplete() {
        assertEquals(99, downloadPercentOrNull(item(DownloadStatus.DOWNLOADING, 0.999f)))
    }

    @Test fun waitingStatusesHaveNoPercentageToShow() {
        // These are blocked on the provider, not moving bytes — a 0% bar would
        // read as a stalled download rather than a queued one.
        listOf(DownloadStatus.QUEUED, DownloadStatus.WAITING, DownloadStatus.READY).forEach { status ->
            assertNull(downloadPercentOrNull(item(status, 0f)))
        }
    }

    @Test fun pausedTransfersKeepTheirLastPercentage() {
        assertEquals(64, downloadPercentOrNull(item(DownloadStatus.PAUSED, 0.6412f)))
        assertNull(downloadPercentOrNull(item(DownloadStatus.PAUSED, 0f)))
    }

    @Test fun completedAndIdleItemsReportNothingEvenWithStaleProgress() {
        assertNull(downloadPercentOrNull(item(DownloadStatus.DOWNLOADED, 1f)))
        assertNull(downloadPercentOrNull(item(DownloadStatus.NONE, 0.5f)))
        assertNull(downloadPercentOrNull(item(DownloadStatus.FAILED, 0.5f)))
    }

    @Test fun zeroAndUnusableFractionsAreSuppressed() {
        assertNull(downloadPercentOrNull(item(DownloadStatus.DOWNLOADING, 0f)))
        assertNull(downloadPercentOrNull(item(DownloadStatus.DOWNLOADING, -1f)))
        assertNull(downloadPercentOrNull(item(DownloadStatus.DOWNLOADING, Float.NaN)))
    }

    @Test fun outOfRangeFractionIsClampedRatherThanOverflowing() {
        assertEquals(100, downloadPercentOrNull(item(DownloadStatus.DOWNLOADING, 4f)))
    }

    private fun item(status: DownloadStatus, progress: Float) = LibraryItemEntity(
        id = 1,
        title = "Book",
        author = "Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.LOCAL,
        downloadStatus = status,
        downloadProgress = progress,
    )
}
