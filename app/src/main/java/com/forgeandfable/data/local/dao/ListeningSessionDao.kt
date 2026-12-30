package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.forgeandfable.data.local.entity.ListeningSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ListeningSessionDao {

    @Query("SELECT * FROM listening_sessions ORDER BY started_at, library_item_id, duration_ms")
    suspend fun getAllSync(): List<ListeningSessionEntity>

    @Query("SELECT * FROM listening_sessions ORDER BY started_at ASC")
    fun observeAll(): Flow<List<ListeningSessionEntity>>

    @Query("SELECT COUNT(*) FROM listening_sessions WHERE library_item_id = :itemId AND started_at = :startedAt AND duration_ms = :durationMs")
    suspend fun countIdentical(itemId: Long, startedAt: Long, durationMs: Long): Int

    @Insert
    suspend fun insert(session: ListeningSessionEntity): Long
}
