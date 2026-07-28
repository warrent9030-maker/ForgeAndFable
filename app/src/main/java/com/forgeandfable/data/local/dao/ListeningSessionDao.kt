package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.forgeandfable.data.local.entity.ListeningSessionEntity

data class HourlyListening(
    val hour: Int,
    val totalMs: Long,
)

@Dao
interface ListeningSessionDao {

    @Query("SELECT * FROM listening_sessions ORDER BY started_at, library_item_id, duration_ms")
    suspend fun getAllSync(): List<ListeningSessionEntity>

    @Query("SELECT COUNT(*) FROM listening_sessions WHERE library_item_id = :itemId AND started_at = :startedAt AND duration_ms = :durationMs")
    suspend fun countIdentical(itemId: Long, startedAt: Long, durationMs: Long): Int

    @Insert
    suspend fun insert(session: ListeningSessionEntity): Long

    @Query(
        """
        SELECT CAST(strftime('%H', started_at / 1000, 'unixepoch', 'localtime') AS INTEGER) AS hour,
               SUM(duration_ms) AS totalMs
        FROM listening_sessions
        WHERE started_at >= :sinceEpochMs
        GROUP BY hour
        ORDER BY totalMs DESC
        """
    )
    suspend fun hourlyListeningSince(sinceEpochMs: Long): List<HourlyListening>

    @Query(
        """
        SELECT CAST(strftime('%H', started_at / 1000, 'unixepoch', 'localtime') AS INTEGER) AS hour,
               SUM(duration_ms) AS totalMs
        FROM listening_sessions
        WHERE started_at >= :sinceEpochMs
        GROUP BY hour
        ORDER BY totalMs DESC
        """
    )
    fun observeHourlyListeningSince(sinceEpochMs: Long): kotlinx.coroutines.flow.Flow<List<HourlyListening>>
}
