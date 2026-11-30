package com.forgeandfable.domain.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridDownloadRecoveryPolicyTest {
    @Test
    fun `batch recovery skips READY audiobooks left after streaming`() {
        assertFalse(
            DebridDownloadRecoveryPolicy.includeInBatchRecovery(
                mediaType = MediaType.AUDIOBOOK,
                downloadStatus = DownloadStatus.READY,
            ),
        )
    }

    @Test
    fun `batch recovery still includes queued or downloading audiobooks`() {
        assertTrue(
            DebridDownloadRecoveryPolicy.includeInBatchRecovery(
                mediaType = MediaType.AUDIOBOOK,
                downloadStatus = DownloadStatus.QUEUED,
            ),
        )
        assertTrue(
            DebridDownloadRecoveryPolicy.includeInBatchRecovery(
                mediaType = MediaType.AUDIOBOOK,
                downloadStatus = DownloadStatus.DOWNLOADING,
            ),
        )
    }

    @Test
    fun `batch recovery still includes READY ebooks`() {
        assertTrue(
            DebridDownloadRecoveryPolicy.includeInBatchRecovery(
                mediaType = MediaType.EBOOK,
                downloadStatus = DownloadStatus.READY,
            ),
        )
    }

    @Test
    fun `batch recovery never resumes a user-paused row`() {
        assertFalse(
            DebridDownloadRecoveryPolicy.includeInBatchRecovery(
                mediaType = MediaType.EBOOK,
                downloadStatus = DownloadStatus.PAUSED,
            ),
        )
        assertFalse(
            DebridDownloadRecoveryPolicy.includeInBatchRecovery(
                mediaType = MediaType.AUDIOBOOK,
                downloadStatus = DownloadStatus.PAUSED,
            ),
        )
    }

    @Test
    fun `cold start skips the worker when nothing is waiting`() {
        assertFalse(DebridDownloadRecoveryPolicy.hasBatchWork(pending = emptyList(), retryable = emptyList()))
    }

    @Test
    fun `cold start skips rows the batch run would ignore anyway`() {
        val streamedAudiobook = row(MediaType.AUDIOBOOK, DownloadStatus.READY)
        val paused = row(MediaType.EBOOK, DownloadStatus.PAUSED)
        val alreadyOnDisk = row(MediaType.EBOOK, DownloadStatus.DOWNLOADING, localFilePath = "/books/a.epub")
        assertFalse(
            DebridDownloadRecoveryPolicy.hasBatchWork(
                pending = listOf(streamedAudiobook, paused, alreadyOnDisk),
                retryable = emptyList(),
            ),
        )
    }

    @Test
    fun `cold start enqueues for an interrupted download or a retryable failure`() {
        assertTrue(
            DebridDownloadRecoveryPolicy.hasBatchWork(
                pending = listOf(row(MediaType.AUDIOBOOK, DownloadStatus.DOWNLOADING)),
                retryable = emptyList(),
            ),
        )
        assertTrue(
            DebridDownloadRecoveryPolicy.hasBatchWork(
                pending = emptyList(),
                retryable = listOf(row(MediaType.EBOOK, DownloadStatus.FAILED)),
            ),
        )
    }

    private fun row(
        mediaType: MediaType,
        status: DownloadStatus,
        localFilePath: String? = null,
    ) = LibraryItemEntity(
        title = "Book",
        author = "Author",
        mediaType = mediaType,
        format = if (mediaType == MediaType.AUDIOBOOK) MediaFormat.M4B else MediaFormat.EPUB,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "id-$status",
        downloadStatus = status,
        localFilePath = localFilePath,
    )
}
