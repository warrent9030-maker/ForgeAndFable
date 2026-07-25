package com.forgeandfable.domain.scraper

import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress
import java.net.UnknownHostException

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

    /** Reject literal non-public targets; hostnames are enforced by [PublicOnlyDns]. */
    fun isPrivateHost(host: String): Boolean {
        val normalized = host.trim().trimEnd('.').lowercase()
        if (normalized == "localhost" || normalized.endsWith(".localhost")) return true
        if (!normalized.isIpLiteral()) return false
        return runCatching {
            InetAddress.getByName(normalized).isPrivateOrLocal()
        }.getOrDefault(true)
    }

    private fun String.isIpLiteral(): Boolean = ipv4LiteralRegex.matches(this) || contains(':')

    internal fun InetAddress.isPrivateOrLocal(): Boolean {
        val raw = address
        if (
            isAnyLocalAddress ||
            isLoopbackAddress ||
            isLinkLocalAddress ||
            isSiteLocalAddress ||
            isMulticastAddress
        ) {
            return true
        }

        if (raw.size == 16) {
            val first = raw[0].toInt() and 0xff
            val second = raw[1].toInt() and 0xff
            val third = raw[2].toInt() and 0xff
            val fourth = raw[3].toInt() and 0xff
            val isUniqueLocal = first and 0xfe == 0xfc
            val isDocumentation = first == 0x20 && second == 0x01 && third == 0x0d && fourth == 0xb8
            val isTeredo = first == 0x20 && second == 0x01 && third == 0x00 && fourth == 0x00
            val isSixToFour = first == 0x20 && second == 0x02
            return isUniqueLocal || isDocumentation || isTeredo || isSixToFour
        }

        if (raw.size == 4) {
            val first = raw[0].toInt() and 0xff
            val second = raw[1].toInt() and 0xff
            val third = raw[2].toInt() and 0xff
            return when {
                first == 0 -> true
                first == 100 && second in 64..127 -> true // shared address space (CGNAT)
                first == 192 && second == 0 && third == 0 -> true
                first == 192 && second == 0 && third == 2 -> true // documentation
                first == 198 && second in 18..19 -> true // benchmark networks
                first == 198 && second == 51 && third == 100 -> true // documentation
                first == 203 && second == 0 && third == 113 -> true // documentation
                first >= 240 -> true // reserved/broadcast
                else -> false
            }
        }

        return false
    }

    sealed interface ValidationResult {
        data object Valid : ValidationResult
        data class Invalid(val reason: String) : ValidationResult
    }
}

/** Enforces the same public-address rule at connection time, closing DNS-rebinding gaps. */
class PublicOnlyDns(
    private val delegate: Dns = Dns.SYSTEM,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        if (addresses.isEmpty() || addresses.any { with(ScraperRequestPolicy) { it.isPrivateOrLocal() } }) {
            throw UnknownHostException("Scraper host resolved to a non-public address")
        }
        return addresses
    }
}
