package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.forgeandfable.data.local.entity.BookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE library_item_id = :itemId ORDER BY position_ms ASC")
    fun observeByItemId(itemId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE library_item_id = :itemId ORDER BY position_ms ASC")
    suspend fun getByItemId(itemId: Long): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Delete
    suspend fun delete(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}
