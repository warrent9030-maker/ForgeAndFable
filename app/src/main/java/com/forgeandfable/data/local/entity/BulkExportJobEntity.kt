package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persisted record of a bulk export job.
 *
 * Each row represents one user-initiated bulk export (e.g. Send-to-Kindle).
 * The [bookIds] are stored as a JSON array of longs.
 */
@Entity(
    tableName = "bulk_export_jobs",
    indices = [Index("created_at")],
)
data class BulkExportJobEntity(
    @PrimaryKey
    val id: String,

    @ColumnInfo(name = "user_id", defaultValue = "'local'")
    val userId: String = "local",

    /** JSON array of book IDs, e.g. "[1,2,3]". */
    @ColumnInfo(name = "book_ids")
    val bookIds: String,

    @ColumnInfo(name = "destination_email")
    val destinationEmail: String,

    @ColumnInfo(name = "status")
    val status: String = Status.QUEUED.name,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,

    /** JSON or plain-text failure reasons per book. */
    @ColumnInfo(name = "failure_log")
    val failureLog: String? = null,
) {
    enum class Status {
        QUEUED,
        PREPARING,
        SENDING,
        DONE,
        FAILED,
    }

    companion object {
        // Audit fix B6: was a CSV ("1,2,3"). CSV in a TEXT column collides
        // with any future query key use and breaks if a book ID is ever
        // reformatted. JSON array survives any punctuation in the IDs.
        fun encodeBookIds(ids: List<Long>): String = ids.toString()
        fun decodeBookIds(json: String): List<Long> =
            json.trim().removePrefix("[").removeSuffix("]")
                .split(",")
                .mapNotNull { it.trim().toLongOrNull() }
    }
}
