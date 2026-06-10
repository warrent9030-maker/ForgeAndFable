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
                val normalizedSearch = normalizeEndpointPagination(
                    label = "search.pagination",
                    endpoint = contract.endpoints.search,
                    errors = errors,
                )
                if (errors.isNotEmpty()) ValidationResult.Invalid(errors.joinToString("; "))
                else ValidationResult.Valid(
                    contract.copy(
                        endpoints = contract.endpoints.copy(search = normalizedSearch),
                    ),
                )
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

    private fun normalizeEndpointPagination(
        label: String,
        endpoint: EndpointDef,
        errors: MutableList<String>,
    ): EndpointDef {
        val pagination = endpoint.pagination ?: return endpoint
        if (pagination.strategy == PaginationStrategy.NONE) {
            return endpoint.copy(pagination = pagination.copy(strategy = PaginationStrategy.NONE))
        }

        if (pagination.paramName.isBlank()) {
            errors.add("$label.paramName is required")
        } else if (!PAGINATION_PARAM_REGEX.matches(pagination.paramName)) {
            errors.add("$label.paramName must match [A-Za-z0-9_-]+")
        }

        if (pagination.strategy == PaginationStrategy.CURSOR) {
            val cursorPath = pagination.cursorPath.orEmpty()
            if (cursorPath.isBlank()) {
                errors.add("$label.cursorPath is required for cursor pagination")
            } else if (!cursorPath.startsWith("$")) {
                errors.add("$label.cursorPath must start with ${'$'}")
            }
        }

        return endpoint.copy(
            pagination = pagination.copy(
                pageSize = pagination.pageSize.coerceIn(1, 1000),
                maxPages = pagination.maxPages.coerceIn(1, 200),
                maxTotalItems = pagination.maxTotalItems.coerceIn(1, 50_000),
                interRequestDelayMs = pagination.interRequestDelayMs.coerceAtLeast(0L),
            ),
        )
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

    private val PAGINATION_PARAM_REGEX = Regex("[A-Za-z0-9_-]+")
}
