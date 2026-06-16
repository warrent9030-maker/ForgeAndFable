package com.forgeandfable.data.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class DownloadAttemptPolicyTest {

    // ── Transient classification ─────────────────────────────────────

    @Test
    fun ioExceptionIsTransient() {
        assertTrue(DownloadAttemptPolicy.isTransientDownloadError(IOException("connection reset")))
    }

    @Test
    fun socketTimeoutIsTransient() {
        assertTrue(DownloadAttemptPolicy.isTransientDownloadError(SocketTimeoutException("read timed out")))
    }

    @Test
    fun http500MessageIsTransient() {
        assertTrue(
            DownloadAttemptPolicy.isTransientDownloadError(
                IllegalStateException("Download failed for https://x: HTTP 500 Internal Server Error"),
            ),
        )
    }

    @Test
    fun http429RateLimitIsTransient() {
        assertTrue(
            DownloadAttemptPolicy.isTransientDownloadError(
                IllegalStateException("HTTP 429 Too Many Requests"),
            ),
        )
    }

    @Test
    fun http503UnavailableIsTransient() {
        assertTrue(
            DownloadAttemptPolicy.isTransientDownloadError(
                IllegalStateException("HTTP 503 Service Unavailable"),
            ),
        )
    }

    @Test
    fun http404IsNotTransient() {
        assertFalse(
            DownloadAttemptPolicy.isTransientDownloadError(
                IllegalStateException("Download failed for https://x: HTTP 404 Not Found"),
            ),
        )
    }

    @Test
    fun http401IsNotTransient() {
        assertFalse(
            DownloadAttemptPolicy.isTransientDownloadError(
                IllegalStateException("HTTP 401 Unauthorized"),
            ),
        )
    }

    @Test
    fun timeoutMessageIsTransient() {
        assertTrue(
            DownloadAttemptPolicy.isTransientDownloadError(
                IllegalStateException("Source took too long to respond. timeout"),
            ),
        )
    }

    @Test
    fun connectionResetMessageIsTransient() {
        assertTrue(
            DownloadAttemptPolicy.isTransientDownloadError(
                IllegalStateException("unexpected end of stream"),
            ),
        )
    }

    @Test
    fun genericExceptionIsNotTransient() {
        assertFalse(DownloadAttemptPolicy.isTransientDownloadError(RuntimeException("boom")))
    }

    // ── Retry eligibility ─────────────────────────────────────────────

    @Test
    fun failedItemWithinBudgetIsRetryEligible() {
        val item = failedItem(retryCount = 0, localFilePath = null)
        assertTrue(DownloadAttemptPolicy.isRetryEligible(item))
    }

    @Test
    fun failedItemAtMaxBudgetIsNotRetryEligible() {
        val item = failedItem(retryCount = DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS, localFilePath = null)
        assertFalse(DownloadAttemptPolicy.isRetryEligible(item))
    }

    @Test
    fun failedItemWithLocalFileIsNotRetryEligible() {
        val item = failedItem(retryCount = 0, localFilePath = "/data/downloads/book.epub")
        assertFalse(DownloadAttemptPolicy.isRetryEligible(item))
    }

    @Test
    fun nonFailedItemIsNotRetryEligible() {
        val item = failedItem(retryCount = 0, localFilePath = null)
            .copy(downloadStatus = DownloadStatus.WAITING)
        assertFalse(DownloadAttemptPolicy.isRetryEligible(item))
    }

    @Test
    fun exhaustedDetectsTerminalFailure() {
        val item = failedItem(retryCount = DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS, localFilePath = null)
        assertTrue(DownloadAttemptPolicy.isExhausted(item))
    }

    @Test
    fun notExhaustedWhenWithinBudget() {
        val item = failedItem(retryCount = 1, localFilePath = null)
        assertFalse(DownloadAttemptPolicy.isExhausted(item))
    }

    // ── Backoff ───────────────────────────────────────────────────────

    @Test
    fun backoffGrowsThenCaps() {
        assertEquals(0L, DownloadAttemptPolicy.backoffMillis(0))
        assertEquals(1_000L, DownloadAttemptPolicy.backoffMillis(1))
        assertEquals(3_000L, DownloadAttemptPolicy.backoffMillis(2))
        assertEquals(8_000L, DownloadAttemptPolicy.backoffMillis(3))
        assertEquals(8_000L, DownloadAttemptPolicy.backoffMillis(10))
    }

    private fun failedItem(retryCount: Int, localFilePath: String?): LibraryItemEntity =
        LibraryItemEntity(
            id = 1L,
            title = "Book",
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.CUSTOM_SCRAPER,
            sourceId = "src-1",
            remoteUrl = "https://example.com/book.epub",
            localFilePath = localFilePath,
            downloadStatus = DownloadStatus.FAILED,
            downloadError = "boom",
            retryCount = retryCount,
        )
}
