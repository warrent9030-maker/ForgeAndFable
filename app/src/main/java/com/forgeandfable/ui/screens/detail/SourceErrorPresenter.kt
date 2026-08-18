package com.forgeandfable.ui.screens.detail

enum class SourceErrorCategory {
    CONNECTION,
    AUTHORIZATION,
    TIMEOUT,
    RATE_LIMITED,
    INVALID_RESPONSE,
    NO_RESULTS,
    UNSUPPORTED_URL,
    PROVIDER_UNAVAILABLE,
}

data class SourceErrorPresentation(
    val category: SourceErrorCategory,
    val message: String,
    val technicalDetails: String?,
    val retryAfterSeconds: Long? = null,
)

object SourceErrorPresenter {
    fun present(raw: String?): SourceErrorPresentation {
        val detail = raw?.takeIf { it.isNotBlank() }
        val normalized = detail.orEmpty().lowercase()
        val category = categoryFor(normalized) ?: SourceErrorCategory.CONNECTION
        val retryAfter = extractRetryAfter(normalized)
        return SourceErrorPresentation(
            category = category,
            message = when (category) {
                SourceErrorCategory.CONNECTION -> "Source could not be reached. Check your connection and try again."
                SourceErrorCategory.AUTHORIZATION -> when {
                    normalized.contains("credential") ->
                        "Source credentials are missing or invalid. Re-enter them in the source settings."
                    else -> "Source authorization failed. Check the provider settings."
                }
                SourceErrorCategory.TIMEOUT -> "Source took too long to respond. Try again later."
                SourceErrorCategory.RATE_LIMITED -> if (retryAfter != null) {
                    "Source is rate-limited. Try again in ${retryAfter} seconds."
                } else {
                    "Source is rate-limited. Try again in a few minutes."
                }
                SourceErrorCategory.INVALID_RESPONSE -> when {
                    normalized.contains("html") || normalized.contains("web page") ->
                        "Source returned a web page instead of JSON. Use a JSON API provider."
                    else -> "Source response could not be read."
                }
                SourceErrorCategory.NO_RESULTS -> "Source returned no matching results."
                SourceErrorCategory.UNSUPPORTED_URL -> "Source URL is not supported."
                SourceErrorCategory.PROVIDER_UNAVAILABLE -> "Source provider is temporarily unavailable. Try again later."
            },
            technicalDetails = detail,
            retryAfterSeconds = retryAfter,
        )
    }

    fun friendlyMessage(raw: String?): String = present(raw).message

    fun safePrimaryMessage(raw: String?, fallback: String = "Source test failed"): String {
        val detail = raw?.takeIf { it.isNotBlank() } ?: return fallback
        return if (shouldHideRawPrimary(detail)) {
            present(detail).message
        } else {
            detail.take(MAX_PRIMARY_MESSAGE_LENGTH)
        }
    }

    fun shouldHideRawPrimary(raw: String?): Boolean {
        val normalized = raw?.takeIf { it.isNotBlank() }?.lowercase() ?: return false
        return categoryFor(normalized) != null ||
            normalized.contains("http") ||
            HTTP_STATUS_PATTERN.containsMatchIn(normalized) ||
            normalized.contains("exception") ||
            normalized.contains("stacktrace") ||
            normalized.contains("unexpected token") ||
            normalized.contains("offset") ||
            normalized.contains("at path") ||
            normalized.contains("line ") && normalized.contains("column ")
    }

    private fun categoryFor(normalized: String): SourceErrorCategory? =
        when {
            normalized.contains("401") ||
                normalized.contains("403") ||
                normalized.contains("unauthor") ||
                // Must stay ahead of the "empty" match below: "credential is empty"
                // is a missing secret, not an empty result set.
                normalized.contains("credential") ->
                SourceErrorCategory.AUTHORIZATION
            normalized.contains("429") || normalized.contains("rate limit") || normalized.contains("too many requests") ->
                SourceErrorCategory.RATE_LIMITED
            normalized.contains("timeout") || normalized.contains("timed out") ->
                SourceErrorCategory.TIMEOUT
            normalized.contains("html") ||
                normalized.contains("web page") ||
                normalized.contains("json") ||
                normalized.contains("parse") ||
                normalized.contains("offset") ->
                SourceErrorCategory.INVALID_RESPONSE
            normalized.contains("unsupported") || normalized.contains("invalid url") ->
                SourceErrorCategory.UNSUPPORTED_URL
            normalized.contains("empty") || normalized.contains("no results") ->
                SourceErrorCategory.NO_RESULTS
            normalized.contains("http 5") || normalized.contains("unavailable") || normalized.contains("service unavailable") ->
                SourceErrorCategory.PROVIDER_UNAVAILABLE
            else -> null
        }

    private fun extractRetryAfter(normalized: String): Long? {
        val retryAfterPattern = Regex("""retry[_-]?after[:\s]*(\d+)""")
        val match = retryAfterPattern.find(normalized)
        return match?.groupValues?.get(1)?.toLongOrNull()
    }

    private const val MAX_PRIMARY_MESSAGE_LENGTH = 160

    // Matches "status 404" / "code 500" / "error 403" — a 4xx/5xx status named
    // without the word "http" (which is caught separately).
    private val HTTP_STATUS_PATTERN =
        Regex("""(status|code|error)\s*:?\s*[45]\d\d\b""")
}
