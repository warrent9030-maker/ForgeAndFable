package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.forgeandfable.data.local.entity.PlaybackSpeedOverrideEntity

@Dao
interface PlaybackSpeedOverrideDao {

    @Query("SELECT * FROM playback_speed_overrides WHERE library_item_id = :itemId")
    suspend fun getByItemId(itemId: Long): PlaybackSpeedOverrideEntity?

    @Query("SELECT * FROM playback_speed_overrides")
    suspend fun getAllSync(): List<PlaybackSpeedOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(override: PlaybackSpeedOverrideEntity): Long

    @Query(
        """
        UPDATE playback_speed_overrides
        SET playback_speed = :playbackSpeed,
            updated_at = :updatedAt
        WHERE library_item_id = :libraryItemId
        """,
    )
    suspend fun update(
        libraryItemId: Long,
        playbackSpeed: Float,
        updatedAt: Long,
    )

    @Transaction
    suspend fun upsert(
        libraryItemId: Long,
        playbackSpeed: Float,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        val insertedId = insert(
            PlaybackSpeedOverrideEntity(
                libraryItemId = libraryItemId,
                playbackSpeed = playbackSpeed,
                updatedAt = updatedAt,
            ),
        )
        if (insertedId == -1L) {
            update(
                libraryItemId = libraryItemId,
                playbackSpeed = playbackSpeed,
                updatedAt = updatedAt,
            )
        }
    }
}
