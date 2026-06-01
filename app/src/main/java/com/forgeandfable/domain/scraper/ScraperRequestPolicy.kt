package com.forgeandfable.domain.scraper

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress

object ScraperRequestPolicy {
    const val MAX_RESPONSE_BYTES = 5L * 1024L * 1024L

    private val ipv4LiteralRegex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val blockedHeaderNames = setOf(
        "authorization",
        "cookie",
        "proxy-authorization",
        "x-api-key",
        "x-auth-token",
    )

    fun validateHttpUrl(
        url: String,
        allowPrivateHosts: Boolean = false,
    ): ValidationResult {
        val parsed = url.trim().toHttpUrlOrNull()
            ?: return ValidationResult.Invalid("Scraper URL is not a valid HTTP URL")
        return validateHttpUrl(parsed, allowPrivateHosts)
    }

    fun validateHttpUrl(
        url: HttpUrl,
        allowPrivateHosts: Boolean = false,
    ): ValidationResult {
        if (url.scheme != "https" && !allowPrivateHosts) {
            return ValidationResult.Invalid("Scraper URL must use HTTPS")
        }
        if (!allowPrivateHosts && isPrivateHost(url.host)) {
            return ValidationResult.Invalid("Scraper URL must use a public host")
        }
        return ValidationResult.Valid
    }

    fun validateHeaders(headers: Map<String, String>): ValidationResult {
        val blocked = headers.keys.firstOrNull { key ->
            blockedHeaderNames.contains(key.trim().lowercase())
        }
        return if (blocked == null) {
            ValidationResult.Valid
        } else {
            ValidationResult.Invalid("Scraper header '$blocked' is not allowed")
        }
    }

    fun isPrivateHost(host: String): Boolean {
        val normalized = host.trim().trimEnd('.').lowercase()
        if (normalized == "localhost" || normalized.endsWith(".localhost")) return true
        if (!normalized.isIpLiteral()) return false

        return runCatching {
            InetAddress.getByName(normalized).isPrivateOrLocal()
        }.getOrDefault(false)
    }

    private fun String.isIpLiteral(): Boolean =
        ipv4LiteralRegex.matches(this) || contains(":")

    private fun InetAddress.isPrivateOrLocal(): Boolean {
        val address = address
        if (
            isAnyLocalAddress ||
            isLoopbackAddress ||
            isLinkLocalAddress ||
            isSiteLocalAddress ||
            isMulticastAddress
        ) {
            return true
        }

        if (address.size == 16) {
            val first = address[0].toInt() and 0xff
            val second = address[1].toInt() and 0xff
            val third = address[2].toInt() and 0xff
            val fourth = address[3].toInt() and 0xff
            val isUniqueLocal = first and 0xfe == 0xfc
            val isDocumentation = first == 0x20 && second == 0x01 && third == 0x0d && fourth == 0xb8
            return isUniqueLocal || isDocumentation
        }

        return false
    }

    sealed interface ValidationResult {
        data object Valid : ValidationResult
        data class Invalid(val reason: String) : ValidationResult
    }
}
