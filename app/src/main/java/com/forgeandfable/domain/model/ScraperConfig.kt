package com.forgeandfable.domain.model

/**
 * A parsed, validated scraper configuration used by the ScraperEngine
 * to fetch metadata from external sources.
 */
data class ScraperConfig(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val version: String = "1.0.0",
    val configJson: String,               // raw JSON blob
    val sourceType: ScraperSourceType,
    val sourceUrl: String? = null,
    val isDefault: Boolean = false,
    val isActive: Boolean = true,
    val status: ScraperStatus = ScraperStatus.ACTIVE,
    val lastSyncAt: Long? = null,
    val errorMessage: String? = null,
)

enum class ScraperSourceType {
    URL, PASTED_JSON, LOCAL_FILE
}

enum class ScraperStatus {
    ACTIVE, ERROR, DISABLED
}
