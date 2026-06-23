package com.forgeandfable.domain.export

import com.forgeandfable.data.repository.BulkExportRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API endpoint for bulk export operations.
 *
 * This class provides a REST-like interface over the local domain use case,
 * intended to be called from ViewModels / UI controllers. It handles
 * validation, settings reading, job persistence, and worker enqueuing.
 */
@Singleton
class BulkExportApi @Inject constructor(
    private val createBulkExport: CreateBulkExportUseCase,
    private val bulkExportRepository: BulkExportRepository,
) {

    /**
     * POST /api/exports/bulk
     *
     * Accept a list of book IDs and enqueue a bulk export job.
     *
     * @param request The bulk export request containing book IDs as strings.
     * @return [BulkExportResponse] with job ID, status, and work ID for observation, or an error.
     */
    suspend fun createBulkExport(request: BulkExportRequest): BulkExportResponse {
        // Parse IDs — silently drop non-numeric values (defensive)
        val bookIds = request.bookIds.mapNotNull { it.toLongOrNull() }

        if (bookIds.isEmpty()) {
            return BulkExportResponse.Error(
                reason = "No valid book IDs provided",
            )
        }

        return when (val result = createBulkExport(bookIds)) {
            is BulkExportResult.Queued -> BulkExportResponse.Success(
                jobId = result.jobId,
                status = result.status,
                workId = result.workId,
            )
            is BulkExportResult.Invalid -> BulkExportResponse.Error(
                reason = result.reason,
            )
        }
    }

    /**
     * GET /api/exports/:jobId
     *
     * Poll the current status of a bulk export job.
     *
     * @param jobId The job identifier returned by [createBulkExport].
     * @return [KindleExportStatus] snapshot, or null if the job is not found.
     */
    suspend fun getExportStatus(jobId: String): KindleExportStatus? {
        val job = bulkExportRepository.getRecentJobs(limit = 100)
            .find { it.id == jobId }
            ?: return null
        return job.toKindleExportStatus()
    }
}

/**
 * Request DTO for creating a bulk export job.
 */
data class BulkExportRequest(
    val bookIds: List<String>,
)

/**
 * Response DTO for bulk export API calls.
 */
sealed class BulkExportResponse {
    /**
     * Job successfully created and queued.
     */
    data class Success(
        val jobId: String,
        val status: String = "queued",
        val workId: java.util.UUID,
    ) : BulkExportResponse()

    /**
     * Validation or processing error.
     */
    data class Error(
        val reason: String,
    ) : BulkExportResponse()
}
