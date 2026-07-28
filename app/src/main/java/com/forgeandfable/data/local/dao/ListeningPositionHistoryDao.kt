package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.forgeandfable.data.local.entity.ListeningPositionHistoryEntity

@Dao
interface ListeningPositionHistoryDao {
    @Insert
    suspend fun insert(entry: ListeningPositionHistoryEntity): Long

    @Query(
        "SELECT * FROM listening_position_history WHERE library_item_id = :itemId " +
            "ORDER BY recorded_at DESC, id DESC LIMIT :limit",
    )
    suspend fun getForItem(itemId: Long, limit: Int = 20): List<ListeningPositionHistoryEntity>

    @Query(
        "DELETE FROM listening_position_history WHERE library_item_id = :itemId AND id NOT IN " +
            "(SELECT id FROM listening_position_history WHERE library_item_id = :itemId " +
            "ORDER BY recorded_at DESC, id DESC LIMIT :retain)",
    )
    suspend fun trim(itemId: Long, retain: Int)

    @Transaction
    suspend fun insertAndTrim(entry: ListeningPositionHistoryEntity, retain: Int = 20) {
        insert(entry)
        trim(entry.libraryItemId, retain)
    }
}
