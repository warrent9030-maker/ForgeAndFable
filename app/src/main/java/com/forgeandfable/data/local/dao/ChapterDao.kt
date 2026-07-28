package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.forgeandfable.data.local.entity.ChapterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChapterDao {

    @Query("SELECT * FROM chapters ORDER BY library_item_id, chapter_index, start_ms")
    suspend fun getAllSync(): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE library_item_id = :itemId ORDER BY chapter_index ASC")
    suspend fun getForItem(itemId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE library_item_id = :itemId ORDER BY chapter_index ASC")
    fun observeForItem(itemId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT COUNT(*) FROM chapters WHERE library_item_id = :itemId")
    suspend fun countForItem(itemId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE library_item_id = :itemId")
    suspend fun deleteForItem(itemId: Long)

    /**
     * Atomically replace the chapter list for [itemId] with [chapters], keeping
     * chapter_index in ascending order regardless of the supplied order.
     */
    @Transaction
    suspend fun replaceForItem(itemId: Long, chapters: List<ChapterEntity>) {
        deleteForItem(itemId)
        val sorted = chapters.sortedBy { it.startMs }.mapIndexed { index, chapter ->
            chapter.copy(libraryItemId = itemId, chapterIndex = index)
        }
        insertAll(sorted)
    }
}
