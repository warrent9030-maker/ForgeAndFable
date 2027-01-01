package com.forgeandfable.security

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Shared boundary for values that may contain credentials or access-bearing URLs.
 *
 * This is intentionally conservative: a URL with a credential-shaped query parameter is
 * discarded at durable persistence boundaries, while portable backups additionally reject
 * signed/access-bearing query parameters. Diagnostic text is redacted in place so that the
 * surrounding error remains useful to the user.
 */
object SensitiveDataRedactor {
    private val credentialParameterNames = setOf(
        "access_token",
        "api_key",
        "apikey",
        "authorization",
        "bearer",
        "key",
        "password",
        "passwd",
        "secret",
        "token",
    )
    private val accessBearingParameterNames = credentialParameterNames + setOf(
        "expires",
        "hmac",
        "policy",
        "sig",
        "signature",
        "x-amz-credential",
        "x-amz-signature",
    )

    private val bearerPattern = Regex(
        "(?i)(\\bBearer\\s+)[A-Za-z0-9._~+\\-/=]+",
    )
    private val basicPattern = Regex(
        "(?i)(\\bBasic\\s+)[A-Za-z0-9._~+\\-/=]+",
    )
    private val queryCredentialPattern = Regex(
        "(?i)([?&](?:access_token|api_key|apikey|authorization|bearer|key|password|passwd|secret|token)\\s*=\\s*)[^&#\\s]+",
    )
    private val queryAccessBearingPattern = Regex(
        "(?i)([?&](?:access_token|api_key|apikey|authorization|bearer|expires|hmac|key|password|passwd|policy|secret|sig|signature|token|x-amz-credential|x-amz-signature)\\s*=\\s*)[^&#\\s]+",
    )
    private val urlUserInfoPattern = Regex(
        "(?i)(https?://)[^\\s/@:]+:[^\\s/@]+@",
    )
    private val jsonInputPattern = Regex(
        "(?is)JSON\\s+input\\s*:.*",
    )
    private val urlPattern = Regex(
        "(?i)https?://\\S+",
    )

    /** Returns null when [value] is not safe to retain as a durable URL. */
    fun retainSafeUrl(value: String?): String? {
        val trimmed = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (bearerPattern.containsMatchIn(trimmed) ||
            basicPattern.containsMatchIn(trimmed) ||
            queryCredentialPattern.containsMatchIn(trimmed)
        ) {
            return null
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: return trimmed
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        if ((0 until parsed.querySize).any { index ->
                parsed.queryParameterName(index).trim().lowercase() in credentialParameterNames
            }
        ) {
            return null
        }
        return trimmed
    }

    /** Returns null for URLs that are unsafe to put in a portable backup. */
    fun retainBackupSafeUrl(value: String?): String? {
        val trimmed = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (bearerPattern.containsMatchIn(trimmed) ||
            basicPattern.containsMatchIn(trimmed) ||
            queryAccessBearingPattern.containsMatchIn(trimmed)
        ) return null
        val parsed = trimmed.toHttpUrlOrNull() ?: return trimmed
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        if ((0 until parsed.querySize).any { index ->
                parsed.queryParameterName(index).trim().lowercase() in accessBearingParameterNames
            }
        ) return null
        return trimmed
    }

    /** Redacts credentials in human-readable errors without logging or returning the value. */
    fun redactMessage(value: String?): String? = value
        ?.let { jsonInputPattern.replace(it, "JSON input: [REDACTED]") }
        ?.let { queryAccessBearingPattern.replace(it, "$1[REDACTED]") }
        ?.let { bearerPattern.replace(it, "$1[REDACTED]") }
        ?.let { basicPattern.replace(it, "$1[REDACTED]") }
        ?.let { urlUserInfoPattern.replace(it, "$1[REDACTED]@") }
        ?.let { urlPattern.replace(it, "[URL]") }

    fun containsCredentialPattern(value: String): Boolean =
        bearerPattern.containsMatchIn(value) ||
            basicPattern.containsMatchIn(value) ||
            queryAccessBearingPattern.containsMatchIn(value) ||
            urlUserInfoPattern.containsMatchIn(value)

    /**
     * A [Throwable] as one safe log line: each type and redacted message on the
     * cause chain. Passing the throwable itself to `Log` would print its raw
     * `toString()` and stack, which can carry credential-bearing URLs.
     */
    fun describeError(error: Throwable): String =
        generateSequence(error) { it.cause }
            .joinToString(" <- ") { cause ->
                val name = cause::class.java.simpleName.ifBlank { "Throwable" }
                val message = redactMessage(cause.message)?.takeUnless(String::isBlank)
                if (message == null) name else "$name: $message"
            }
}
