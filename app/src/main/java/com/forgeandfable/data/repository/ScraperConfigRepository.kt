package com.forgeandfable.data.repository

import com.forgeandfable.data.local.dao.ScraperConfigDao
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperConfig
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Manages scraper configurations — adding, removing, toggling.
 */
class ScraperConfigRepository(
    private val scraperConfigDao: ScraperConfigDao,
) {

    fun observeAll(): Flow<List<ScraperConfigEntity>> =
        scraperConfigDao.observeAll()

    fun observeActive(): Flow<List<ScraperConfigEntity>> =
        scraperConfigDao.observeActive()

    suspend fun getById(id: Long): ScraperConfigEntity? =
        scraperConfigDao.getById(id)

    suspend fun getDefault(): ScraperConfigEntity? =
        scraperConfigDao.getDefault()

    /** Add a new scraper config.  If marked default, clears others first. */
    suspend fun add(config: ScraperConfigEntity): Long {
        if (config.isDefault) {
            scraperConfigDao.clearDefaultFlag()
        }
        return scraperConfigDao.insert(config)
    }

    suspend fun update(config: ScraperConfigEntity) {
        if (config.isDefault) {
            scraperConfigDao.clearDefaultFlag()
        }
        scraperConfigDao.update(config)
    }

    suspend fun delete(id: Long) {
        scraperConfigDao.deleteById(id)
    }

    suspend fun setStatus(id: Long, status: ScraperStatus, error: String? = null) {
        scraperConfigDao.updateStatus(id, status.name, error)
    }

    // ── Domain mapping ───────────────────────────────────────────

    fun ScraperConfigEntity.toDomain(): ScraperConfig = ScraperConfig(
        id = id,
        name = name,
        description = description,
        version = version,
        configJson = configJson,
        sourceType = sourceType,
        sourceUrl = sourceUrl,
        isDefault = isDefault,
        isActive = isActive,
        status = status,
        lastSyncAt = lastSyncAt,
        errorMessage = errorMessage,
    )
}
