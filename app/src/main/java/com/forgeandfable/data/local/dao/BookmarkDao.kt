package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE library_item_id = :itemId ORDER BY chapter_index, page_number, position_ms, created_at")
    fun observeBookmarks(itemId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM highlights WHERE library_item_id = :itemId ORDER BY chapter_index, page_number, created_at")
    fun observeHighlights(itemId: Long): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM bookmarks")
    suspend fun getAllBookmarksSync(): List<BookmarkEntity>

    @Query("SELECT * FROM highlights")
    suspend fun getAllHighlightsSync(): List<HighlightEntity>

    @Query(
        """
        SELECT * FROM bookmarks
        WHERE library_item_id = :itemId
            AND chapter_index = :chapterIndex
            AND page_number = :pageNumber
            AND ABS(position_ms - :positionMs) <= :toleranceMs
        ORDER BY updated_at DESC
        LIMIT 1
        """,
    )
    suspend fun findNearbyBookmark(
        itemId: Long,
        chapterIndex: Int,
        pageNumber: Int,
        positionMs: Long,
        toleranceMs: Long,
    ): BookmarkEntity?

    /**
     * How many bookmarks already sit at exactly this place. Used by backup
     * restore so importing the same backup twice does not double them up.
     */
    @Query(
        """
        SELECT COUNT(*) FROM bookmarks
        WHERE library_item_id = :itemId
            AND media_type = :mediaType
            AND position_ms = :positionMs
            AND chapter_index = :chapterIndex
            AND page_number = :pageNumber
            AND scroll_fraction = :scrollFraction
        """,
    )
    suspend fun countBookmarksAt(
        itemId: Long,
        mediaType: MediaType,
        positionMs: Long,
        chapterIndex: Int,
        pageNumber: Int,
        scrollFraction: Double,
    ): Int

    /** How many highlights already mark exactly this passage. See [countBookmarksAt]. */
    @Query(
        """
        SELECT COUNT(*) FROM highlights
        WHERE library_item_id = :itemId
            AND chapter_index = :chapterIndex
            AND page_number = :pageNumber
            AND selected_text = :selectedText
            AND locator = :locator
        """,
    )
    suspend fun countHighlightsAt(
        itemId: Long,
        chapterIndex: Int,
        pageNumber: Int,
        selectedText: String,
        locator: String,
    ): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Update
    suspend fun updateBookmark(bookmark: BookmarkEntity)

    @Delete
    suspend fun deleteBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlight(highlight: HighlightEntity): Long

    @Update
    suspend fun updateHighlight(highlight: HighlightEntity)

    @Delete
    suspend fun deleteHighlight(highlight: HighlightEntity)

    @Query("DELETE FROM highlights WHERE id = :highlightId")
    suspend fun deleteHighlightById(highlightId: Long)
}
