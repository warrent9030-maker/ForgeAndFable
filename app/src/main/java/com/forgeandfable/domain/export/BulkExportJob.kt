package com.forgeandfable.domain.export

import com.forgeandfable.data.local.entity.BulkExportJobEntity

/**
 * Domain model for a bulk export job.
 *
 * This is what the rest of the app works with; the entity is an implementation detail.
 */
data class BulkExportJob(
    val id: String,
    val userId: String,
    val bookIds: List<Long>,
    val destinationEmail: String,
    val status: Status,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long? = null,
    val failureLog: String? = null,
) {
    enum class Status {
        QUEUED,
        PREPARING,
        SENDING,
        DONE,
        FAILED,
    }

    val isComplete: Boolean
        get() = status == Status.DONE || status == Status.FAILED
}

/** Convert an entity to the domain model. */
fun BulkExportJobEntity.toDomain(): BulkExportJob = BulkExportJob(
    id = id,
    userId = userId,
    bookIds = BulkExportJobEntity.decodeBookIds(bookIds),
    destinationEmail = destinationEmail,
    status = BulkExportJob.Status.valueOf(status),
    createdAt = createdAt,
    updatedAt = updatedAt,
    completedAt = completedAt,
    failureLog = failureLog,
)

/** Convert a domain model back to an entity. */
fun BulkExportJob.toEntity(): BulkExportJobEntity = BulkExportJobEntity(
    id = id,
    userId = userId,
    bookIds = BulkExportJobEntity.encodeBookIds(bookIds),
    destinationEmail = destinationEmail,
    status = status.name,
    createdAt = createdAt,
    updatedAt = updatedAt,
    completedAt = completedAt,
    failureLog = failureLog,
)
