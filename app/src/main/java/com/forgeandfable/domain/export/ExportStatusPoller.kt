package com.forgeandfable.domain.export

import com.forgeandfable.data.local.entity.BulkExportJobEntity
import com.forgeandfable.data.repository.BulkExportRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Polls the bulk export job status every [intervalMillis].
 *
 * The [fetch] lambda is the abstraction point: in a backend-connected
 * deployment it performs an HTTP GET to `/api/exports/{jobId}`;
 * in the current local-only architecture it reads from
 * [BulkExportRepository] which mirrors the same contract.
 *
 * Polling stops automatically when:
 * - The job reaches a terminal state ([KindleExportStatus.State.DONE] or [FAILED])
 * - The coroutine scope is cancelled
 * - [maxAttempts] is exceeded (optional safety net)
 *
 * @param jobId The export job identifier.
 * @param intervalMillis Delay between polls (default 2 000 ms).
 * @param maxAttempts Optional hard limit to prevent infinite polling.
 * @param fetch Suspending lambda that returns the current status or null on error.
 * @return Cold [Flow] that emits a new [KindleExportStatus] on each poll.
 */
fun exportPollingFlow(
    jobId: String,
    intervalMillis: Long = 2_000L,
    maxAttempts: Int? = null,
    fetch: suspend (String) -> KindleExportStatus?,
): Flow<KindleExportStatus> = flow {
    var attempts = 0
    while (currentCoroutineContext().isActive) {
        if (maxAttempts != null && attempts >= maxAttempts) break
        attempts++

        val status = try {
            fetch(jobId)
        } catch (e: IOException) {
            null
        }

        if (status != null) {
            emit(status)
            if (status.isComplete) break
        }

        delay(intervalMillis)
    }
}

/**
 * Concrete poller backed by [BulkExportRepository].
 *
 * Use this from ViewModels when you need the standard 2-second polling
 * behaviour wired to local storage.
 */
@Singleton
class ExportStatusPoller @Inject constructor(
    private val bulkExportRepository: BulkExportRepository,
) {
    /**
     * Poll [BulkExportRepository] for [jobId] status every 2 seconds.
     *
     * @param jobId The export job UUID.
     * @param intervalMillis Delay between polls (default 2 000 ms).
     * @param maxAttempts Optional hard limit; defaults to no limit.
     */
    fun poll(
        jobId: String,
        intervalMillis: Long = 2_000L,
        maxAttempts: Int? = null,
    ): Flow<KindleExportStatus> = exportPollingFlow(
        jobId = jobId,
        intervalMillis = intervalMillis,
        maxAttempts = maxAttempts,
        fetch = { id ->
            val domainJob = bulkExportRepository.getRecentJobs(limit = 1)
                .find { it.id == id }
            domainJob?.toKindleExportStatus()
        },
    )
}

/**
 * Convert a [com.forgeandfable.domain.export.BulkExportJob] to the UI-facing
 * [KindleExportStatus] model.
 *
 * This mapping interprets the persisted entity state into the finer-grained
 * progress snapshot the UI expects.
 */
internal fun BulkExportJob.toKindleExportStatus(): KindleExportStatus {
    // Parse failureLog if present. Expected format (from KindleExportWorker):
    // "id|title|reason,id2|title2|reason2" or JSON "[]"
    val failures = parseFailureLog(failureLog)

    val processed = when (status) {
        BulkExportJob.Status.DONE, BulkExportJob.Status.FAILED -> bookIds.size
        else -> (bookIds.size * 0.5).toInt() // indeterminate mid-progress
    }

    return KindleExportStatus(
        jobId = id,
        totalBooks = bookIds.size,
        processedCount = processed.coerceIn(0, bookIds.size),
        state = when (status) {
            BulkExportJob.Status.QUEUED -> KindleExportStatus.State.QUEUED
            BulkExportJob.Status.PREPARING -> KindleExportStatus.State.PREPARING
            BulkExportJob.Status.SENDING -> KindleExportStatus.State.SENDING
            BulkExportJob.Status.DONE -> KindleExportStatus.State.DONE
            BulkExportJob.Status.FAILED -> KindleExportStatus.State.FAILED
        },
        failures = failures,
        whitelistWarning = failures.any { it.reason.contains("whitelist", ignoreCase = true) },
    )
}

private fun parseFailureLog(log: String?): List<KindleExportStatus.BookFailure> {
    if (log.isNullOrBlank() || log == "[]") return emptyList()
    return log.split(",").mapNotNull { segment ->
        val parts = segment.split("|", limit = 3)
        if (parts.size >= 3) {
            KindleExportStatus.BookFailure(
                bookId = parts[0].toLongOrNull() ?: 0L,
                title = parts[1],
                reason = parts[2],
            )
        } else null
    }
}
