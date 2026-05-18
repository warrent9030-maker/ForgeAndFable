package com.forgeandfable.domain.scraper

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus

object ScraperConfigImporter {

    fun buildConfig(input: String): ImportResult {
        val raw = input.trim()
        if (raw.isBlank()) {
            return ImportResult.Invalid("Paste a scraper JSON config first")
        }
        if (raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)
        ) {
            return ImportResult.Invalid("URL imports are not supported yet. Paste the raw JSON config for now.")
        }

        return when (val validation = JsonScraperParser.validate(raw)) {
            is JsonScraperParser.ValidationResult.Invalid ->
                ImportResult.Invalid(validation.reason)
            is JsonScraperParser.ValidationResult.Valid -> {
                val contract = validation.contract
                ImportResult.Valid(
                    ScraperConfigEntity(
                        name = contract.name,
                        description = contract.description,
                        version = contract.version,
                        configJson = raw,
                        sourceType = ScraperSourceType.PASTED_JSON,
                        sourceUrl = null,
                        isDefault = false,
                        isActive = true,
                        status = ScraperStatus.ACTIVE,
                        errorMessage = null,
                    ),
                )
            }
        }
    }

    sealed interface ImportResult {
        data class Valid(val config: ScraperConfigEntity) : ImportResult
        data class Invalid(val reason: String) : ImportResult
    }
}
