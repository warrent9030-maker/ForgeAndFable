package com.forgeandfable.domain.download

import com.forgeandfable.domain.model.DownloadStatus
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
}
