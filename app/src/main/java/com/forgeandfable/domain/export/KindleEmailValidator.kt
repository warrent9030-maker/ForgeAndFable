package com.forgeandfable.domain.export

/**
 * Validation utilities for Kindle Send-to-Kindle email addresses.
 * Centralised so the export dialog and settings screen share the same rules.
 */
object KindleEmailValidator {

    private val KINDLE_REGEX = Regex("""
        ^[A-Za-z0-9._%+-]+@(?:free\.)?kindle\.com$
    """.trimIndent().replace("\n", "").replace(" ", ""))

    fun isValid(email: String): Boolean =
        email.isNotBlank() && KINDLE_REGEX.matches(email.trim())

    fun validationMessage(email: String): String? = when {
        email.isBlank() -> null
        !email.contains("@") -> "Email must contain @"
        !KINDLE_REGEX.matches(email.trim()) -> "Must end with @kindle.com or @free.kindle.com"
        else -> null
    }
}
