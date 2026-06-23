package com.forgeandfable.domain.export

import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import java.util.UUID
import javax.inject.Inject

/**
 * Result of a [CreateBulkExportUseCase] invocation.
 */
sealed class BulkExportResult {
    /** Job successfully created and queued. */
    data class Queued(
        val jobId: String,
        val workId: java.util.UUID,
        val status: String = "queued",
    ) : BulkExportResult()

    /** Validation failed — the request should not proceed. */
    data class Invalid(
        val reason: String,
    ) : BulkExportResult()
}

/**
 * The bulk-export "API endpoint".
 *
 * Accepts a list of book IDs, validates them, reads the user's saved
 * Kindle destination from settings, persists a job record, and enqueues
 * the background worker.
 *
 * This is designed to be called from a ViewModel in response to user
 * interaction (e.g. tapping "Send to Kindle" in the bulk-actions toolbar).
 */
open class CreateBulkExportUseCase @Inject constructor(
    private val libraryItemDao: LibraryItemDao,
    private val userSettingsDao: UserSettingsDao,
    private val bulkExportJobQueue: BulkExportJobQueue,
) {

    open suspend operator fun invoke(bookIds: List<Long>): BulkExportResult {
        // 1. Non-empty check
        if (bookIds.isEmpty()) {
            return BulkExportResult.Invalid("No books selected")
        }

        // 2. Deduplicate while preserving order
        val uniqueIds = bookIds.distinct()

        // 3. Verify all IDs exist in the library
        val missing = mutableListOf<Long>()
        uniqueIds.forEach { id ->
            if (libraryItemDao.getById(id) == null) {
                missing += id
            }
        }
        if (missing.isNotEmpty()) {
            return BulkExportResult.Invalid(
                "Book(s) not found: ${missing.joinToString(", ")}"
            )
        }

        // 4. Read user's saved Kindle destination preference
        val settings = userSettingsDao.get()
        val email = settings?.kindleEmail?.trim().orEmpty()
        if (email.isBlank()) {
            return BulkExportResult.Invalid(
                "Kindle email not configured. Set it in Settings → Send-to-Kindle."
            )
        }
        if (!KindleEmailValidator.isValid(email)) {
            return BulkExportResult.Invalid(
                "Invalid Kindle email: $email"
            )
        }

        // 5. Create job record and queue worker
        val created = bulkExportJobQueue.createAndEnqueue(
            bookIds = uniqueIds,
            destinationEmail = email,
        )

        return BulkExportResult.Queued(jobId = created.jobId, workId = created.workId)
    }
}
