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

    fun secondaryResultPenalty(query: String, vararg metadata: String?): Int {
        val normalizedQuery = normalize(query)
        val fields = metadata.map { normalize(it.orEmpty()) }.filter { it.isNotBlank() }
        if (fields.isEmpty()) return 0

        val title = fields.first()
        val combined = fields.joinToString(" ")
        val termPenalty = SECONDARY_PATTERNS.sumOf { pattern ->
            val searchableText = if (pattern.titleOnly) title else combined
            when {
                !searchableText.contains(pattern.term) -> 0
                pattern.intentTerms.any { normalizedQuery.contains(it) } -> 0
                else -> pattern.penalty
            }
        }
        val authorPenalty = SECONDARY_AUTHOR_PATTERNS.sumOf { pattern ->
            when {
                fields.drop(1).none { it.contains(pattern.term) } -> 0
                pattern.intentTerms.any { normalizedQuery.contains(it) } -> 0
                else -> pattern.penalty
            }
        }
        val publisherPenalty = SECONDARY_PUBLISHER_PATTERNS.sumOf { pattern ->
            when {
                fields.drop(1).none { it.contains(pattern.term) } -> 0
                pattern.intentTerms.any { normalizedQuery.contains(it) } -> 0
                else -> pattern.penalty
            }
        }

        return termPenalty + authorPenalty + publisherPenalty
    }

    fun likelyNovelBoost(
        query: String,
        title: String,
        author: String?,
        editionCount: Int = 0,
        ebookCount: Int = 0,
    ): Int {
        val normalizedQuery = comparableQueryForTitle(query, title)
        val normalizedTitle = comparableTitleForQuery(query, title)
        val normalizedAuthor = normalize(author.orEmpty())
        val queryTokens = significantTokens(normalizedQuery)
        val titleTokens = normalizedTitle.split(" ").filter { it.isNotBlank() }

        if (queryTokens.isEmpty()) return 0
        if (!containsAllQueryTokens(normalizedTitle, normalizedQuery)) return 0
        if (secondaryResultPenalty(query, title, author) > 0) return 0
        if (normalizedTitle == normalizedQuery && queryTokens.size > 1) return 0

        return listOf(
            if (titleTokens.size > queryTokens.size) 45 else 0,
            if (NOVEL_SUBTITLE_PATTERNS.any { it.containsMatchIn(normalizedTitle) }) 95 else 0,
            if (SERIES_NUMBER_PATTERNS.any { it.containsMatchIn(normalizedTitle) }) 65 else 0,
            if (KNOWN_FICTION_AUTHORS.any { normalizedAuthor.contains(it) }) 45 else 0,
            if (editionCount >= 20) 35 else if (editionCount >= 8) 20 else 0,
            if (ebookCount >= 5) 20 else if (ebookCount >= 2) 10 else 0,
        ).sum().coerceAtMost(260)
    }

    fun broadSeriesTitlePenalty(query: String, title: String): Int {
        val normalizedQuery = comparableQueryForTitle(query, title)
        val normalizedTitle = comparableTitleForQuery(query, title)
        val queryTokens = significantTokens(normalizedQuery)

        return when {
            queryTokens.size < 2 -> 0
            normalizedTitle != normalizedQuery -> 0
            queryAsksForSecondaryItem(normalizedQuery) -> 0
            NOVEL_SUBTITLE_PATTERNS.any { it.containsMatchIn(normalizedTitle) } -> 0
            else -> 180
        }
    }

    fun canonicalSeriesBoost(query: String, title: String, author: String?): Int {
        val normalizedQuery = normalize(query)
        val normalizedTitle = normalizeForCanonicalTitle(title)
        val normalizedAuthor = normalize(author.orEmpty())

        return when {
            isHarryPotterQuery(normalizedQuery) &&
                secondaryResultPenalty(query, title, author) == 0 &&
                normalizedAuthor.contains("rowling") &&
                normalizedTitle in HARRY_POTTER_CANONICAL_NOVELS -> 60
            else -> 0
        }
    }

    fun queryAwareSecondaryPenalty(query: String, vararg metadata: String?): Int {
        return secondaryResultPenalty(query, *metadata)
    }

    fun containsAllQueryTokens(text: String, normalizedQuery: String): Boolean {
        val queryTokens = significantTokens(normalizedQuery)
        if (queryTokens.isEmpty()) return false
        val textTokens = text.split(" ").toSet()
        return queryTokens.all { it in textTokens }
    }

    private fun significantTokens(normalizedText: String): List<String> =
        normalizedText.split(" ").filter { it.length > 2 }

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

    private fun queryAsksForSecondaryItem(normalizedQuery: String): Boolean =
        SECONDARY_PATTERNS.any { pattern ->
            pattern.intentTerms.any { normalizedQuery.contains(it) }
        }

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

    private data class SecondaryPattern(
        val term: String,
        val intentTerms: List<String>,
        val penalty: Int = 140,
        val titleOnly: Boolean = false,
    )

    private val companionIntent = listOf("companion", "guide", "reference")
    private val guideIntent = listOf("guide", "study", "summary", "lesson", "teacher", "sparknotes", "spark notes")
    private val activityIntent = listOf(
        "activity",
        "coloring",
        "colouring",
        "sticker",
        "craft",
        "cross stitch",
        "crochet",
        "knitting",
        "origami",
        "kit",
    )
    private val collectionIntent = listOf(
        "box set",
        "boxed set",
        "collection",
        "complete collection",
        "omnibus",
        "bundle",
    )
    private val mediaIntent = listOf(
        "cinematic",
        "film",
        "films",
        "movie",
        "screenplay",
        "from the films",
        "soundtrack",
        "music",
        "sheet music",
        "piano",
        "score",
    )
    private val merchIntent = listOf("poster", "posters", "annual", "artifact", "vault", "exhibition", "calendar")
    private val referenceIntent = listOf("encyclopedia", "encyclopaedia", "dictionary", "atlas", "reference")
    private val stationeryIntent = listOf("journal", "notebook", "calendar", "planner")

    private val SECONDARY_PATTERNS = listOf(
        SecondaryPattern("companion", companionIntent),
        SecondaryPattern("unofficial", guideIntent, penalty = 160),
        SecondaryPattern("trivia", listOf("trivia", "quiz"), penalty = 150),
        SecondaryPattern("quiz", listOf("trivia", "quiz"), penalty = 150),
        SecondaryPattern("summary", guideIntent, penalty = 150),
        SecondaryPattern("study guide", guideIntent, penalty = 180),
        SecondaryPattern("lesson guide", guideIntent, penalty = 170),
        SecondaryPattern("lesson plan", guideIntent, penalty = 170),
        SecondaryPattern("teacher guide", guideIntent, penalty = 170),
        SecondaryPattern("sparknotes", guideIntent, penalty = 200),
        SecondaryPattern("spark notes", guideIntent, penalty = 200),
        SecondaryPattern("poster annual", merchIntent, penalty = 180),
        SecondaryPattern("poster book", merchIntent, penalty = 180),
        SecondaryPattern("posters", merchIntent, penalty = 150),
        SecondaryPattern("poster", merchIntent, penalty = 150),
        SecondaryPattern("annual", merchIntent, penalty = 110),
        SecondaryPattern("coloring", activityIntent, penalty = 180),
        SecondaryPattern("colouring", activityIntent, penalty = 180),
        SecondaryPattern("activity", activityIntent, penalty = 160),
        SecondaryPattern("sticker", activityIntent, penalty = 160),
        SecondaryPattern("craft", activityIntent, penalty = 140),
        SecondaryPattern("cross stitch", activityIntent, penalty = 160),
        SecondaryPattern("crochet", activityIntent, penalty = 160),
        SecondaryPattern("knitting", activityIntent, penalty = 160),
        SecondaryPattern("origami", activityIntent, penalty = 160),
        SecondaryPattern("kit", activityIntent, penalty = 120),
        SecondaryPattern("pop up guide", companionIntent + guideIntent, penalty = 180),
        SecondaryPattern("exhibition", merchIntent, penalty = 150),
        SecondaryPattern("artifact", merchIntent, penalty = 150),
        SecondaryPattern("vault", merchIntent, penalty = 150),
        SecondaryPattern("cinematic guide", mediaIntent + guideIntent, penalty = 180),
        SecondaryPattern("from the films", mediaIntent, penalty = 170),
        SecondaryPattern("from the film", mediaIntent, penalty = 170),
        SecondaryPattern("film", mediaIntent, penalty = 110),
        SecondaryPattern("movie", mediaIntent, penalty = 110),
        SecondaryPattern("screenplay", mediaIntent, penalty = 170),
        SecondaryPattern("soundtrack", mediaIntent, penalty = 210),
        SecondaryPattern("sheet music", mediaIntent, penalty = 200),
        SecondaryPattern("music from", mediaIntent, penalty = 180),
        SecondaryPattern("piano", mediaIntent, penalty = 160),
        SecondaryPattern("score", mediaIntent, penalty = 150),
        SecondaryPattern("boxed set", collectionIntent, penalty = 170),
        SecondaryPattern("box set", collectionIntent, penalty = 170),
        SecondaryPattern("complete collection", collectionIntent, penalty = 170),
        SecondaryPattern("omnibus", collectionIntent, penalty = 150),
        SecondaryPattern("series bundle", collectionIntent, penalty = 170),
        SecondaryPattern("encyclopedia", referenceIntent, penalty = 170),
        SecondaryPattern("encyclopaedia", referenceIntent, penalty = 170),
        SecondaryPattern("dictionary", referenceIntent, penalty = 150),
        SecondaryPattern("atlas", referenceIntent, penalty = 150),
        SecondaryPattern("journal", stationeryIntent, penalty = 150),
        SecondaryPattern("notebook", stationeryIntent, penalty = 150),
        SecondaryPattern("calendar", stationeryIntent + merchIntent, penalty = 150),
        SecondaryPattern("planner", stationeryIntent, penalty = 150),
    )

    private val SECONDARY_AUTHOR_PATTERNS = listOf(
        SecondaryPattern("various artists", mediaIntent, penalty = 180),
        SecondaryPattern("john williams", mediaIntent, penalty = 160),
        SecondaryPattern("delta education", activityIntent + guideIntent, penalty = 160),
        SecondaryPattern("sparknotes", guideIntent, penalty = 200),
        SecondaryPattern("spark notes", guideIntent, penalty = 200),
    )

    private val SECONDARY_PUBLISHER_PATTERNS = listOf(
        SecondaryPattern("delta education", activityIntent + guideIntent, penalty = 160),
        SecondaryPattern("music sales", mediaIntent, penalty = 180),
        SecondaryPattern("music publications", mediaIntent, penalty = 180),
        SecondaryPattern("hal leonard", mediaIntent, penalty = 180),
        SecondaryPattern("alfred music", mediaIntent, penalty = 180),
        SecondaryPattern("warner bros publications", mediaIntent, penalty = 180),
        SecondaryPattern("sony music", mediaIntent, penalty = 180),
        SecondaryPattern("atlantic records", mediaIntent, penalty = 180),
        SecondaryPattern("sparknotes", guideIntent, penalty = 200),
    )

    private val NOVEL_SUBTITLE_PATTERNS = listOf(
        Regex("\\band the\\b"),
        Regex("\\bthe [a-z0-9]+ of\\b"),
        Regex("\\bof the\\b"),
    )

    private val SERIES_NUMBER_PATTERNS = listOf(
        Regex("\\bbook (one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\b"),
        Regex("\\bvolume (one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\b"),
        Regex("\\bvol (one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\b"),
        Regex("\\b#\\d+\\b"),
    )

    private val KNOWN_FICTION_AUTHORS = listOf(
        "j k rowling",
        "jk rowling",
        "brandon sanderson",
        "frank herbert",
        "j r r tolkien",
        "jrr tolkien",
        "rick riordan",
    )
}
