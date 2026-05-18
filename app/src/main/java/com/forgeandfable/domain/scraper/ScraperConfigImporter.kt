package com.forgeandfable.domain.scraper

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus

object ScraperConfigImporter {

    fun buildConfig(input: String, sourceUrl: String? = null): ImportResult {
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
            is JsonScraperParser.ValidationResult.Valid ->
                ImportResult.Valid(validation.contract.toEntity(raw, sourceUrl))
            is JsonScraperParser.ValidationResult.Invalid ->
                buildAdapterConfig(raw, validation.reason, sourceUrl)
        }
    }

    private fun buildAdapterConfig(
        raw: String,
        fallbackReason: String,
        sourceUrl: String?,
    ): ImportResult {
        return when (val conversion = AdapterScraperConverter.convert(raw)) {
            is AdapterScraperConverter.ConversionResult.NotAdapterSchema ->
                ImportResult.Invalid(fallbackReason)
            is AdapterScraperConverter.ConversionResult.Invalid ->
                ImportResult.Invalid(conversion.reason)
            is AdapterScraperConverter.ConversionResult.Converted -> {
                when (val validation = JsonScraperParser.validate(conversion.configJson)) {
                    is JsonScraperParser.ValidationResult.Invalid ->
                        ImportResult.Invalid(validation.reason)
                    is JsonScraperParser.ValidationResult.Valid ->
                        ImportResult.Valid(conversion.contract.toEntity(conversion.configJson, sourceUrl))
                }
            }
        }
    }

    private fun ScraperContract.toEntity(
        configJson: String,
        sourceUrl: String?,
    ): ScraperConfigEntity =
        ScraperConfigEntity(
            name = name,
            description = description,
            version = version,
            configJson = configJson,
            sourceType = if (sourceUrl == null) ScraperSourceType.PASTED_JSON else ScraperSourceType.URL,
            sourceUrl = sourceUrl,
            isDefault = false,
            isActive = true,
            status = ScraperStatus.ACTIVE,
            errorMessage = null,
        )

    sealed interface ImportResult {
        data class Valid(val config: ScraperConfigEntity) : ImportResult
        data class Invalid(val reason: String) : ImportResult
    }
}
