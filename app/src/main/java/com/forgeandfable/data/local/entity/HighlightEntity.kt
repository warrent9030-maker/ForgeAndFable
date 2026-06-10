package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "highlights",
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
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    @ColumnInfo(name = "library_item_id")
    val libraryItemId: Long,

    @ColumnInfo(name = "chapter_index")
    val chapterIndex: Int = 0,

    @ColumnInfo(name = "page_number")
    val pageNumber: Int = 0,

    @ColumnInfo(name = "selected_text")
    val selectedText: String,

    val locator: String = "",

    val color: String = "yellow",

    val note: String = "",

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
)
