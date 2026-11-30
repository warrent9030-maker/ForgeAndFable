package com.forgeandfable.data.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Centralizes transient-error classification and the automatic retry budget so the
 * foreground download path ([com.forgeandfable.ui.screens.detail.BookDetailViewModel]),
 * the background worker ([com.forgeandfable.domain.download.DebridDownloadRetryWorker]),
 * and the HTTP layer ([AppStorageDownloader]) all agree on what is retriable and when to
 * give up.
 *
 * The goal is to ride out transient failures (a flaky debrid CDN, a momentary connection
 * reset, a slow first byte) without forcing the user to tap Retry repeatedly. Once an item
 * has burned through [MAX_AUTO_RETRY_ATTEMPTS] it is marked terminally FAILED and the user
 * must manually retry (which always resets the budget).
 */
object DownloadAttemptPolicy {

    /** Maximum number of automatic background retries for a single item before giving up. */
    const val MAX_AUTO_RETRY_ATTEMPTS = 5

    /**
     * True for failures that are worth retrying: network-level I/O failures and HTTP statuses
     * that are conventionally transient. A 4xx that isn't a rate-limit/auth blip is treated as
     * permanent so we don't waste attempts fighting a genuinely broken URL.
     */
    fun isTransientDownloadError(throwable: Throwable): Boolean {
        val message = throwable.message?.lowercase().orEmpty()
        // Storage and permission failures require user action even though they are I/O errors.
        if (message.contains("enospc") || message.contains("no space left") || message.contains("permission denied")) return false
        if (throwable is IOException) return true

        // Substring cues reused from SourceErrorPresenter so the wording the repositories
        // already produce keeps classifying consistently.
        return when {
            message.contains("timeout") || message.contains("timed out") -> true
            message.contains("429") || message.contains("rate limit") || message.contains("too many requests") -> true
            message.contains("http 5") || message.contains("unavailable") || message.contains("service unavailable") -> true
            // Transient-ish HTTP codes commonly surfaced in the synthesized download error
            // strings (see AppStorageDownloader): "HTTP 408", "HTTP 425", etc.
            transientHttpStatusPattern.containsMatchIn(message) -> true
            message.contains("connection reset") ||
                message.contains("source could not be reached") ||
                message.contains("network") ||
                message.contains("unable to resolve host") ||
                message.contains("failed to connect") ||
                message.contains("broken pipe") ||
                message.contains("unexpected end of stream") ||
                message.contains("eof") -> true
            else -> false
        }
    }

    /**
     * Whether a stored item is eligible to be picked up by the background worker for another
     * automatic attempt: terminally/pending-failed, no local file yet, and within the budget.
     */
    fun isRetryEligible(item: LibraryItemEntity): Boolean =
        item.downloadStatus == DownloadStatus.FAILED &&
            !item.downloadCancellationRequested &&
            item.localFilePath.isNullOrBlank() &&
            item.retryCount < MAX_AUTO_RETRY_ATTEMPTS

    fun failureRetryCount(current: Int, error: Throwable): Int =
        if (isTransientDownloadError(error)) current else MAX_AUTO_RETRY_ATTEMPTS

    /** Whether the budget is exhausted and the item should be shown as a hard failure. */
    fun isExhausted(item: LibraryItemEntity): Boolean =
        item.downloadStatus == DownloadStatus.FAILED &&
            item.retryCount >= MAX_AUTO_RETRY_ATTEMPTS

    /** Next backoff value after [attempt] (0-indexed) attempts have failed. */
    fun backoffMillis(attempt: Int): Long = when (attempt) {
        0 -> 0L
        1 -> 1_000L
        2 -> 3_000L
        else -> 8_000L
    }

    // Matches "HTTP 408", "HTTP 409", "HTTP 425", "HTTP 429" and any 5xx embedded in the
    // human-readable error strings built by AppStorageDownloader.
    private val transientHttpStatusPattern = Regex("""http\s+\b(408|409|425|429|5\d\d)\b""")
}
