package com.forgeandfable.data.repository

import com.forgeandfable.data.local.dao.ScraperConfigDao
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperConfig
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.domain.scraper.ScraperConfigSecurity
import com.forgeandfable.domain.scraper.ScraperSecretStore
import com.forgeandfable.security.SensitiveDataRedactor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Manages scraper configurations — adding, removing, toggling.
 */
class ScraperConfigRepository(
    private val scraperConfigDao: ScraperConfigDao,
    private val secretStore: ScraperSecretStore,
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
        val secured = secure(config)
        if (secured.isDefault) {
            scraperConfigDao.clearDefaultFlag()
        }
        return scraperConfigDao.insert(secured)
    }

    suspend fun update(config: ScraperConfigEntity) {
        val secured = secure(config)
        if (secured.isDefault) {
            scraperConfigDao.clearDefaultFlag()
        }
        scraperConfigDao.update(secured)
    }

    suspend fun delete(id: Long) {
        scraperConfigDao.getById(id)?.let { config ->
            ScraperConfigSecurity.credentialReference(config.configJson)
                ?.let { reference -> secretStore.remove(reference) }
        }
        scraperConfigDao.deleteById(id)
    }

    /** Migrates legacy inline credentials before any background sync can use the config. */
    suspend fun migrateLegacyCredentials() {
        scraperConfigDao.getAllSync().forEach { existing ->
            // If keystore-backed storage is temporarily unavailable, remove the inline value
            // and leave the source visibly unhealthy. Never retain the legacy secret just
            // because migration could not complete in this process.
            val secured = runCatching { secure(existing) }
                .getOrElse { ScraperConfigSecurity.restoreFromBackup(existing) }
            if (secured != existing) {
                scraperConfigDao.update(secured)
            }
        }
    }

    suspend fun setStatus(id: Long, status: ScraperStatus, error: String? = null) {
        scraperConfigDao.updateStatus(id, status.name, SensitiveDataRedactor.redactMessage(error))
    }

    private suspend fun secure(config: ScraperConfigEntity): ScraperConfigEntity {
        val result = ScraperConfigSecurity.secureForPersistence(config, secretStore)
        result.oldSecretReference?.let { reference -> secretStore.remove(reference) }
        return result.entity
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
