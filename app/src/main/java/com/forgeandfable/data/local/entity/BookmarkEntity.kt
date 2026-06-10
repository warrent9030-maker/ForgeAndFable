package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.forgeandfable.domain.model.MediaType

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = LibraryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["library_item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["library_item_id"]),
    ],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    @ColumnInfo(name = "library_item_id")
    val libraryItemId: Long,

    @ColumnInfo(name = "media_type")
    val mediaType: MediaType,

    @ColumnInfo(name = "position_ms")
    val positionMs: Long = 0L,

    @ColumnInfo(name = "chapter_index")
    val chapterIndex: Int = 0,

    @ColumnInfo(name = "page_number")
    val pageNumber: Int = 0,

    @ColumnInfo(name = "scroll_fraction")
    val scrollFraction: Double = 0.0,

    val label: String = "",

    val note: String = "",

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
)
