package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One row per chapter, on a book-wide timeline.
 *
 * `start_ms`/`end_ms` are absolute within the whole audiobook (multi-file books
 * have cumulative offsets baked in). `source_part_index` + `source_offset_ms`
 * remember which file the chapter lives in and its offset there, so a book-wide
 * seek can be mapped to `(mediaItemIndex, positionInItem)` for ExoPlayer.
 */
@Entity(
    tableName = "chapters",
    indices = [Index(value = ["library_item_id"])],
    foreignKeys = [
        ForeignKey(
            entity = LibraryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["library_item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    @ColumnInfo(name = "library_item_id")
    val libraryItemId: Long,

    @ColumnInfo(name = "chapter_index")
    val chapterIndex: Int,

    val title: String,

    @ColumnInfo(name = "start_ms")
    val startMs: Long,

    @ColumnInfo(name = "end_ms")
    val endMs: Long? = null,

    @ColumnInfo(name = "source_part_index")
    val sourcePartIndex: Int = 0,

    @ColumnInfo(name = "source_offset_ms")
    val sourceOffsetMs: Long = 0L,
)
