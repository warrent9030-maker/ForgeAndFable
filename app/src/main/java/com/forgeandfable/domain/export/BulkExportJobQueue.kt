package com.forgeandfable.domain.export

import java.util.UUID

/**
 * Minimal interface for enqueuing bulk-export jobs.
 *
 * Abstracts the persistence + work-scheduling layer so the use-case
 * stays testable without needing Android [Context] or WorkManager.
 */
interface BulkExportJobQueue {
    /**
     * Persist a job and enqueue background processing.
     *
     * @return both the app-level job ID and the WorkManager work ID.
     */
    suspend fun createAndEnqueue(
        bookIds: List<Long>,
        destinationEmail: String,
    ): CreatedJob

    data class CreatedJob(
        val jobId: String,
        val workId: UUID,
    )
}
