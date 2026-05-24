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

    fun canonicalSeriesBoost(query: String, title: String, author: String?): Int {
        val normalizedQuery = normalize(query)
        val normalizedTitle = normalizeForCanonicalTitle(title)
        val normalizedAuthor = normalize(author.orEmpty())

        return when {
            isHarryPotterQuery(normalizedQuery) &&
                !queryAsksForSecondaryHarryPotterItem(normalizedQuery) &&
                normalizedAuthor.contains("rowling") &&
                normalizedTitle in HARRY_POTTER_CANONICAL_NOVELS -> 360
            else -> 0
        }
    }

    fun queryAwareSecondaryPenalty(query: String, vararg metadata: String?): Int {
        val normalizedQuery = normalize(query)
        if (!isHarryPotterQuery(normalizedQuery) || queryAsksForSecondaryHarryPotterItem(normalizedQuery)) {
            return 0
        }

        val fields = metadata.map { normalize(it.orEmpty()) }.filter { it.isNotBlank() }
        if (fields.isEmpty()) return 0

        val title = fields.first()
        val combined = fields.joinToString(" ")
        val secondaryTermPenalty = HARRY_POTTER_SECONDARY_TERMS.count { combined.contains(it) } * 140
        val genericTitlePenalty = if (title == "harry potter") 180 else 0

        return secondaryTermPenalty + genericTitlePenalty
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

    private fun isHarryPotterQuery(normalizedQuery: String): Boolean =
        normalizedQuery.hasToken("harry") && normalizedQuery.hasToken("potter")

    private fun queryAsksForSecondaryHarryPotterItem(normalizedQuery: String): Boolean =
        HARRY_POTTER_SECONDARY_INTENT_TERMS.any { normalizedQuery.contains(it) }

    private fun normalizeForCanonicalTitle(title: String): String =
        normalize(title)
            .replace("sorcerer s stone", "sorcerer stone")
            .replace("philosopher s stone", "philosopher stone")

    private val HARRY_POTTER_CANONICAL_NOVELS = setOf(
        "harry potter and the philosopher stone",
        "harry potter and the sorcerer stone",
        "harry potter and the chamber of secrets",
        "harry potter and the prisoner of azkaban",
        "harry potter and the goblet of fire",
        "harry potter and the order of the phoenix",
        "harry potter and the half blood prince",
        "harry potter and the deathly hallows",
    )

    private val HARRY_POTTER_SECONDARY_TERMS = listOf(
        "artifact vault",
        "boxed set",
        "box set",
        "broder",
        "cinematic guide",
        "coloring book",
        "colouring book",
        "companion",
        "complete collection",
        "craft",
        "cross stitch",
        "exhibition",
        "from the films",
        "guide to hogwarts",
        "points de croix",
        "pop up guide",
        "poster annual",
        "poster book",
        "series 1 4",
        "series 1 7",
        "vault",
    )

    private val HARRY_POTTER_SECONDARY_INTENT_TERMS = listOf(
        "artifact",
        "boxed set",
        "box set",
        "broder",
        "cinematic",
        "coloring",
        "colouring",
        "collection",
        "companion",
        "craft",
        "cross stitch",
        "exhibition",
        "films",
        "guide",
        "hogwarts",
        "points de croix",
        "pop up",
        "poster",
        "series",
        "vault",
    )

    private val LOW_VALUE_TITLE_TERMS = listOf(
        "trivia",
        "quiz",
        "poster",
        "posters",
        "poster annual",
        "poster book",
        "kit",
        "study guide",
        "lesson guide",
        "lesson plan",
        "teacher guide",
        "summary",
        "companion",
        "cinematic guide",
        "coloring book",
        "colouring book",
        "complete collection",
        "boxed set",
        "box set",
        "exhibition",
        "artifact vault",
        "pop up guide",
        "cross stitch",
        "points de croix",
        "guide to hogwarts",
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
        "from the films",
        "vault",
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
