package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.forgeandfable.data.local.entity.ProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProgressDao {

    @Query("SELECT * FROM progress WHERE library_item_id = :itemId")
    suspend fun getByItemId(itemId: Long): ProgressEntity?

    @Query("SELECT * FROM progress WHERE library_item_id = :itemId")
    fun observeByItemId(itemId: Long): Flow<ProgressEntity?>

    @Query("""
        SELECT p.* FROM progress p 
        INNER JOIN library_items li ON li.id = p.library_item_id
        WHERE p.is_completed = 0 
        ORDER BY p.last_updated_at DESC 
        LIMIT 1
    """)
    fun observeLastActive(): Flow<ProgressEntity?>

    @Query("SELECT * FROM progress WHERE is_completed = 0 ORDER BY last_updated_at DESC")
    fun observeInProgress(): Flow<List<ProgressEntity>>

    @Query("SELECT * FROM progress")
    suspend fun getAllSync(): List<ProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ProgressEntity): Long

    @Update
    suspend fun update(progress: ProgressEntity)

    @Query("DELETE FROM progress WHERE library_item_id = :itemId")
    suspend fun deleteByItemId(itemId: Long)
}
