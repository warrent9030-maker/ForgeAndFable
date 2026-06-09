package com.forgeandfable.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ScraperConfigDao {

    @Query("SELECT * FROM scraper_configs ORDER BY is_default DESC, name ASC")
    fun observeAll(): Flow<List<ScraperConfigEntity>>

    @Query("SELECT * FROM scraper_configs WHERE is_active = 1 ORDER BY is_default DESC")
    fun observeActive(): Flow<List<ScraperConfigEntity>>

    @Query("SELECT * FROM scraper_configs WHERE id = :id")
    suspend fun getById(id: Long): ScraperConfigEntity?

    @Query("SELECT * FROM scraper_configs")
    suspend fun getAllSync(): List<ScraperConfigEntity>

    @Query("SELECT * FROM scraper_configs WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): ScraperConfigEntity?

    @Query("SELECT * FROM scraper_configs WHERE is_default = 1 LIMIT 1")
    suspend fun getDefault(): ScraperConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(config: ScraperConfigEntity): Long

    @Update
    suspend fun update(config: ScraperConfigEntity)

    @Delete
    suspend fun delete(config: ScraperConfigEntity)

    @Query("DELETE FROM scraper_configs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE scraper_configs SET is_default = 0")
    suspend fun clearDefaultFlag()

    @Query("UPDATE scraper_configs SET status = :status, error_message = :errorMessage WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, errorMessage: String? = null)
}
