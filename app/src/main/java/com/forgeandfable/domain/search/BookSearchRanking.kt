package com.forgeandfable.domain.search

object BookSearchRanking {
    fun normalize(text: String): String =
        text.lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    fun comparableTitleForQuery(query: String, title: String): String {
        val normalizedQuery = normalize(query)
        val normalizedTitle = normalize(title)
        return when {
            isHarryPotterBookOneAlias(normalizedQuery, normalizedTitle) ->
                normalizedTitle.replaceToken("philosopher", "sorcerer")
            else -> normalizedTitle
        }
    }

    fun comparableQueryForTitle(query: String, title: String): String {
        val normalizedQuery = normalize(query)
        val normalizedTitle = normalize(title)
        return when {
            isHarryPotterBookOneAlias(normalizedQuery, normalizedTitle) ->
                normalizedQuery.replaceToken("philosopher", "sorcerer")
            else -> normalizedQuery
        }
    }

    fun lowValuePenalty(vararg metadata: String?): Int {
        val fields = metadata.map { normalize(it.orEmpty()) }.filter { it.isNotBlank() }
        if (fields.isEmpty()) return 0

        val title = fields.first()
        val combined = fields.joinToString(" ")
        val titlePenalty = LOW_VALUE_TITLE_TERMS.count { title.contains(it) } * 80
        val metadataPenalty = LOW_VALUE_METADATA_TERMS.count { combined.contains(it) } * 90
        val authorPenalty = LOW_VALUE_AUTHORS.count { author ->
            fields.drop(1).any { it.contains(author) }
        } * 120
        val publisherPenalty = LOW_VALUE_PUBLISHERS.count { publisher ->
            fields.drop(1).any { it.contains(publisher) }
        } * 120

        return titlePenalty + metadataPenalty + authorPenalty + publisherPenalty
    }

    fun containsAllQueryTokens(text: String, normalizedQuery: String): Boolean {
        val queryTokens = normalizedQuery.split(" ").filter { it.length > 2 }
        if (queryTokens.isEmpty()) return false
        val textTokens = text.split(" ").toSet()
        return queryTokens.all { it in textTokens }
    }

    private fun isHarryPotterBookOneAlias(normalizedQuery: String, normalizedTitle: String): Boolean {
        val combined = "$normalizedQuery $normalizedTitle"
        if (!combined.contains("harry potter") || !combined.hasToken("stone")) return false

        val queryHasSorcerer = normalizedQuery.hasToken("sorcerer")
        val queryHasPhilosopher = normalizedQuery.hasToken("philosopher")
        val titleHasSorcerer = normalizedTitle.hasToken("sorcerer")
        val titleHasPhilosopher = normalizedTitle.hasToken("philosopher")

        return (queryHasSorcerer && titleHasPhilosopher) ||
            (queryHasPhilosopher && titleHasSorcerer)
    }

    private fun String.hasToken(token: String): Boolean =
        split(" ").any { it == token }

    private fun String.replaceToken(from: String, to: String): String =
        split(" ").joinToString(" ") { if (it == from) to else it }

    private val LOW_VALUE_TITLE_TERMS = listOf(
        "trivia",
        "quiz",
        "poster",
        "posters",
        "kit",
        "study guide",
        "lesson guide",
        "lesson plan",
        "teacher guide",
        "summary",
        "companion",
        "unofficial",
        "sparknotes",
        "spark notes",
        "soundtrack",
        "music from",
        "sheet music",
        "piano",
        "score",
    )

    private val LOW_VALUE_METADATA_TERMS = listOf(
        "soundtrack",
        "music",
        "kit",
        "lesson",
        "teacher",
        "classroom",
        "study guide",
        "summary",
        "companion",
        "unofficial",
        "sparknotes",
    )

    private val LOW_VALUE_AUTHORS = listOf(
        "various artists",
        "john williams",
        "delta education",
        "sparknotes",
        "spark notes",
    )

    private val LOW_VALUE_PUBLISHERS = listOf(
        "delta education",
        "music sales",
        "music publications",
        "hal leonard",
        "alfred music",
        "warner bros publications",
        "sony music",
        "atlantic records",
        "sparknotes",
    )
}
