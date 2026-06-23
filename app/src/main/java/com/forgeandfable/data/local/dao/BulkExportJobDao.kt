package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.forgeandfable.data.local.entity.BulkExportJobEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BulkExportJobDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(job: BulkExportJobEntity)

    @Update
    suspend fun update(job: BulkExportJobEntity)

    @Query("SELECT * FROM bulk_export_jobs WHERE id = :id")
    suspend fun getById(id: String): BulkExportJobEntity?

    @Query("SELECT * FROM bulk_export_jobs WHERE id = :id")
    fun observeById(id: String): Flow<BulkExportJobEntity?>

    @Query("SELECT * FROM bulk_export_jobs ORDER BY created_at DESC")
    fun observeAll(): Flow<List<BulkExportJobEntity>>

    @Query("SELECT * FROM bulk_export_jobs ORDER BY created_at DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 50): List<BulkExportJobEntity>

    @Query("DELETE FROM bulk_export_jobs WHERE created_at < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long)
}
