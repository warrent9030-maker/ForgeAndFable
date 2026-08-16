package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "progress",
    foreignKeys = [
        ForeignKey(
            entity = LibraryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["library_item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["library_item_id"], unique = true),
    ],
)
data class ProgressEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    @ColumnInfo(name = "library_item_id")
    val libraryItemId: Long,

    /** Normalised 0.0 … 1.0 */
    val progress: Double = 0.0,

    @ColumnInfo(name = "current_chapter")
    val currentChapter: String? = null,

    @ColumnInfo(name = "chapter_index")
    val chapterIndex: Int = 0,

    @ColumnInfo(name = "current_page")
    val currentPage: Int = 0,

    @ColumnInfo(name = "position_ms")
    val positionMs: Long = 0L,

    @ColumnInfo(name = "last_updated_at")
    val lastUpdatedAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean = false,

    /**
     * Set to the id of the linked edition this row was mirrored from, and null
     * once the user actually reads or listens to *this* item.
     *
     * A mirrored row carries a trustworthy [progress] fraction but only a
     * best-effort [positionMs]/[currentPage]/[chapterIndex], because the writer
     * does not always know the target's page count or chapter layout. Consumers
     * that do know it — the reader, once the book is parsed — should recompute
     * the concrete position from [progress] while this is non-null.
     *
     * Declared without a `defaultValue` to match the bare `ALTER TABLE … ADD
     * COLUMN` used by the v28 migration.
     */
    @ColumnInfo(name = "mirrored_from_item_id")
    val mirroredFromItemId: Long? = null,
)
