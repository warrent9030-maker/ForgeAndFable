package com.forgeandfable.domain.search

/**
 * Orders custom-source hits after a title-only search.
 * Author text is not sent to the source; it only picks which tier a hit belongs to.
 * Inside a tier, [rank]'s `thenBy` decides the order; without it the sort is stable,
 * so the source's own order holds.
 */
object SourceResultRanker {
    fun <T> rank(
        items: List<T>,
        title: String,
        author: String?,
        titleOf: (T) -> String,
        authorOf: (T) -> String,
        thenBy: Comparator<in T>? = null,
    ): List<T> {
        if (author.isNullOrBlank() && thenBy == null) return items
        val query = Query.of(title, author.orEmpty())
        val byTier = compareBy<Pair<T, Int>> { it.second }
        val order = if (thenBy == null) byTier else byTier.then(Comparator { a, b -> thenBy.compare(a.first, b.first) })
        return items
            .map { it to query.tier(titleOf(it), authorOf(it)) }
            .sortedWith(order)
            .map { it.first }
    }

    internal fun tier(
        queryTitle: String,
        queryAuthor: String,
        resultTitle: String,
        resultAuthor: String,
    ): Int = Query.of(queryTitle, queryAuthor).tier(resultTitle, resultAuthor)

    internal fun titlesMatch(queryTitle: String, resultTitle: String): Boolean =
        Query.of(queryTitle, "").titleMatches(normalize(resultTitle))

    internal fun authorsMatch(
        queryAuthor: String,
        resultAuthor: String,
        resultTitle: String = "",
    ): Boolean {
        val query = Query.of("", queryAuthor)
        return query.authorMatches(tokens(resultAuthor)) || query.authorMatches(tokens(resultTitle))
    }

    internal fun normalize(value: String): String =
        value.lowercase()
            .replace(NON_WORD, " ")
            .trim()
            .replace(WHITESPACE, " ")

    private class Query(
        val title: String,
        val mainTitle: String,
        val authorTokens: List<String>,
    ) {
        fun tier(resultTitle: String, resultAuthor: String): Int {
            val result = normalize(resultTitle)
            if (!titleMatches(result)) return 2
            val matchesAuthor = authorMatches(tokens(resultAuthor)) ||
                authorMatches(tokens(titleRemainder(result)))
            return if (matchesAuthor) 0 else 1
        }

        /**
         * The result holds the whole query title as words, or holds the query's
         * main title when the query carries a subtitle or series suffix the source
         * left off ("Project Hail Mary: A Novel" → "Project Hail Mary").
         */
        fun titleMatches(result: String): Boolean {
            if (title.isEmpty() || result.isEmpty()) return false
            return result.containsPhrase(title) ||
                (mainTitle.isNotEmpty() && result.containsPhrase(mainTitle))
        }

        /**
         * Two shared name tokens, or the query's surname (its last token), or the
         * only token of a one-word author. A shared first name alone is not enough.
         */
        fun authorMatches(resultTokens: Set<String>): Boolean {
            if (authorTokens.isEmpty()) return false
            val shared = authorTokens.count { it in resultTokens }
            return shared >= 2 || authorTokens.last() in resultTokens
        }

        /** Words of the result title outside the matched query title, where an author credit can sit. */
        private fun titleRemainder(result: String): String {
            val padded = " $result "
            val matched = if (padded.contains(" $title ")) title else mainTitle
            return padded.replaceFirst(" $matched ", " ")
        }

        companion object {
            fun of(title: String, author: String): Query {
                val normalizedTitle = normalize(title)
                val mainTitle = normalize(title.split(*SUBTITLE_DELIMITERS).first())
                return Query(
                    title = normalizedTitle,
                    mainTitle = mainTitle.takeIf { it != normalizedTitle }.orEmpty(),
                    authorTokens = tokens(author).toList(),
                )
            }
        }
    }

    private fun String.containsPhrase(phrase: String): Boolean = " $this ".contains(" $phrase ")

    private fun tokens(value: String): Set<String> =
        normalize(value).split(' ')
            .filter { it.length >= 2 && it !in NAME_PARTICLES }
            .toCollection(LinkedHashSet())

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val WHITESPACE = Regex("\\s+")
    private val SUBTITLE_DELIMITERS = arrayOf(":", "(", "[", " - ", " – ", " — ")

    /**
     * Name particles, suffixes and the "Unknown" placeholder sources fill in for a
     * missing author. Each matches far too many unrelated authors on its own.
     */
    private val NAME_PARTICLES = setOf(
        "de", "la", "le", "du", "da", "di", "del", "della", "der", "den", "van", "von",
        "ten", "ter", "the", "and", "by", "jr", "sr", "ii", "iii", "mr", "mrs", "ms", "dr",
        "unknown",
    )
}
