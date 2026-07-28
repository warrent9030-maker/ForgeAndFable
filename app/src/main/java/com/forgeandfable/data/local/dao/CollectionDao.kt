package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.CollectionItemCrossRef
import com.forgeandfable.data.local.entity.LibraryItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CollectionEntity>>

    @Query(
        """
        SELECT * FROM collections
        WHERE EXISTS (
            SELECT 1 FROM collection_items
            WHERE collection_items.collection_id = collections.id
        )
        ORDER BY sort_order ASC, name COLLATE NOCASE ASC
        """,
    )
    fun observeNonEmptyCollections(): Flow<List<CollectionEntity>>

    @Query(
        """
        SELECT collections.* FROM collections
        INNER JOIN collection_items ON collection_items.collection_id = collections.id
        WHERE collection_items.library_item_id = :itemId
        ORDER BY collections.sort_order ASC, collections.name COLLATE NOCASE ASC
        """,
    )
    fun observeCollectionsForItem(itemId: Long): Flow<List<CollectionEntity>>

    @Query(
        """
        SELECT library_items.* FROM library_items
        INNER JOIN collection_items ON collection_items.library_item_id = library_items.id
        WHERE collection_items.collection_id = :collectionId
        ORDER BY collection_items.added_at DESC
        """,
    )
    fun observeItemsInCollection(collectionId: Long): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM collection_items ORDER BY added_at DESC")
    fun observeAllItemRefs(): Flow<List<CollectionItemCrossRef>>

    @Query("SELECT * FROM collections ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    suspend fun getAllSync(): List<CollectionEntity>

    @Query("SELECT * FROM collection_items ORDER BY collection_id, library_item_id")
    suspend fun getAllItemRefsSync(): List<CollectionItemCrossRef>

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun getById(id: Long): CollectionEntity?

    @Query("SELECT * FROM collections WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun getByName(name: String): CollectionEntity?

    @Query(
        """
        SELECT COUNT(*) FROM collection_items
        WHERE collection_id = :collectionId AND library_item_id = :itemId
        """,
    )
    suspend fun hasItem(collectionId: Long, itemId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(collection: CollectionEntity): Long

    @Update
    suspend fun update(collection: CollectionEntity)

    @Delete
    suspend fun delete(collection: CollectionEntity)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(ref: CollectionItemCrossRef)

    @Query(
        """
        DELETE FROM collection_items
        WHERE collection_id = :collectionId AND library_item_id = :itemId
        """,
    )
    suspend fun removeItem(collectionId: Long, itemId: Long)
}
