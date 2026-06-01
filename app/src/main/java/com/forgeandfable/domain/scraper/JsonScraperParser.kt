package com.forgeandfable.domain.scraper

import kotlinx.serialization.json.Json

/**
 * Parses and validates raw JSON strings against [ScraperContract].
 *
 * --- Usage ---
 * val contract = JsonScraperParser.parse(rawJson)
 *     ?: return@withContext Result.failure(ParseException(...))
 */
object JsonScraperParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * Attempt to deserialise [rawJson] into a [ScraperContract].
     * Returns null if the JSON is structurally invalid.
     */
    fun parse(rawJson: String): ScraperContract? = runCatching {
        json.decodeFromString<ScraperContract>(rawJson)
    }.getOrNull()

    /**
     * Validate a contract without returning it — useful for "test"
     * actions in the UI before saving.
     */
    fun validate(rawJson: String): ValidationResult {
        return when (val contract = parse(rawJson)) {
            null -> ValidationResult.Invalid("Malformed JSON or missing required fields")
            else -> {
                val errors = mutableListOf<String>()
                if (contract.baseUrl.isBlank()) errors.add("baseUrl is required")
                if (contract.endpoints.search.path.isBlank()) errors.add("search.path is required")
                validateBaseUrl(contract.baseUrl)?.let(errors::add)
                validateHeaders("headers", contract.headers)?.let(errors::add)
                validateHeaders("search.headers", contract.endpoints.search.headers)?.let(errors::add)
                if (errors.isNotEmpty()) ValidationResult.Invalid(errors.joinToString("; "))
                else ValidationResult.Valid(contract)
            }
        }
    }

    private fun validateBaseUrl(baseUrl: String): String? {
        if (baseUrl.isBlank()) return null
        return when (val validation = ScraperRequestPolicy.validateHttpUrl(baseUrl)) {
            is ScraperRequestPolicy.ValidationResult.Invalid -> validation.reason
            ScraperRequestPolicy.ValidationResult.Valid -> null
        }
    }

    private fun validateHeaders(label: String, headers: Map<String, String>): String? =
        when (val validation = ScraperRequestPolicy.validateHeaders(headers)) {
            is ScraperRequestPolicy.ValidationResult.Invalid -> "$label: ${validation.reason}"
            ScraperRequestPolicy.ValidationResult.Valid -> null
        }

    sealed interface ValidationResult {
        data class Valid(val contract: ScraperContract) : ValidationResult
        data class Invalid(val reason: String) : ValidationResult
    }
}
