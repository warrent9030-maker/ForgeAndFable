package com.forgeandfable.domain.search

/**
 * Orders custom-source hits after a title-only search.
 * Author text is not sent to the source; it only picks which tier a hit belongs to.
 * The sort is stable, so the source's own order holds inside a tier.
 */
object SourceResultRanker {
    fun <T> rank(
        items: List<T>,
        title: String,
        author: String?,
        titleOf: (T) -> String,
        authorOf: (T) -> String,
    ): List<T> {
        if (author.isNullOrBlank()) return items
        return items.sortedWith(
            compareBy { tier(title, author, titleOf(it), authorOf(it)) },
        )
    }

    internal fun tier(
        queryTitle: String,
        queryAuthor: String,
        resultTitle: String,
        resultAuthor: String,
    ): Int = when {
        titlesMatch(queryTitle, resultTitle) && authorsMatch(queryAuthor, resultAuthor, resultTitle) -> 0
        titlesMatch(queryTitle, resultTitle) -> 1
        else -> 2
    }

    internal fun titlesMatch(queryTitle: String, resultTitle: String): Boolean {
        val query = normalize(queryTitle)
        val result = normalize(resultTitle)
        return query.isNotEmpty() && result.contains(query)
    }

    internal fun authorsMatch(
        queryAuthor: String,
        resultAuthor: String,
        resultTitle: String = "",
    ): Boolean {
        val queryTokens = tokens(queryAuthor)
        if (queryTokens.isEmpty()) return false
        return tokens(resultAuthor).any { it in queryTokens } ||
            tokens(resultTitle).any { it in queryTokens }
    }

    private fun tokens(value: String): Set<String> =
        normalize(value).split(' ').filter { it.length >= 2 }.toSet()

    internal fun normalize(value: String): String =
        value.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
}
