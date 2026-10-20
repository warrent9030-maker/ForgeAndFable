package com.forgeandfable.domain.search

/**
 * Decodes HTML character references in source text.
 * Numeric references are `&#39;` and `&#x27;`. Named references are the small set
 * that shows up in book titles and authors.
 */
object HtmlEntities {
    fun decode(value: String): String {
        if (!value.contains('&')) return value
        val out = StringBuilder(value.length)
        var index = 0
        while (index < value.length) {
            if (value[index] != '&') {
                out.append(value[index])
                index++
                continue
            }
            val end = value.indexOf(';', index + 1)
            val body = if (end == -1 || end - index > MAX_ENTITY_LENGTH) {
                null
            } else {
                value.substring(index + 1, end)
            }
            val decoded = body?.let(::decodeReference)
            if (decoded == null) {
                out.append('&')
                index++
            } else {
                out.append(decoded)
                index = end + 1
            }
        }
        return out.toString()
    }

    private fun decodeReference(body: String): String? = when {
        body.startsWith("#x", ignoreCase = true) -> decodeCodePoint(body.substring(2), radix = 16)
        body.startsWith("#") -> decodeCodePoint(body.substring(1), radix = 10)
        else -> NAMED[body]
    }

    private fun decodeCodePoint(digits: String, radix: Int): String? {
        if (digits.isEmpty() || digits.any { it.isWhitespace() }) return null
        val code = digits.toIntOrNull(radix) ?: return null
        if (code !in Character.MIN_CODE_POINT..Character.MAX_CODE_POINT || code in 0xD800..0xDFFF) return null
        return String(Character.toChars(code))
    }

    private const val MAX_ENTITY_LENGTH = 32

    private val NAMED = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to "\u00A0",
        "lsquo" to "\u2018",
        "rsquo" to "\u2019",
        "ldquo" to "\u201C",
        "rdquo" to "\u201D",
        "ndash" to "\u2013",
        "mdash" to "\u2014",
        "hellip" to "\u2026",
    )
}
