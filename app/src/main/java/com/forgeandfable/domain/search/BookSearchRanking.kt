package com.forgeandfable.domain.search

object BookSearchRanking {
    data class AuthorEvidence(
        val title: String,
        val author: String?,
        val editionCount: Int = 0,
        val ebookCount: Int = 0,
    )

    // Compiled once: normalize runs for every title, author and query a
    // ranking pass looks at, and compiling these per call dominated the sort.
    private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")
    private val WHITESPACE = Regex("\\s+")
    private val AUTHOR_SEPARATORS = Regex("\\s+(?:and|&)\\s+|,")

    fun normalize(text: String): String =
        text.lowercase()
            .replace(NON_ALPHANUMERIC, " ")
            .trim()
            .replace(WHITESPACE, " ")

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
        val comparableQuery = when {
            isHarryPotterBookOneAlias(normalizedQuery, normalizedTitle) ->
                normalizedQuery.replaceToken("philosopher", "sorcerer")
            else -> normalizedQuery
        }
        return trimBroadSeriesQueryModifiers(comparableQuery, exactTitle = normalizedTitle)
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

    fun requestedSecondaryIntentBoost(query: String, vararg metadata: String?): Int {
        val normalizedQuery = normalize(query)
        val fields = metadata.map { normalize(it.orEmpty()) }.filter { it.isNotBlank() }
        if (fields.isEmpty()) return 0

        val title = fields.first()
        val combined = fields.joinToString(" ")
        val titleBoost = SECONDARY_PATTERNS.maxOf { pattern ->
            when {
                !pattern.intentTerms.any { normalizedQuery.contains(it) } -> 0
                title.contains(pattern.term) -> pattern.penalty + 50
                else -> 0
            }
        }
        val metadataBoost = SECONDARY_PATTERNS.maxOf { pattern ->
            when {
                !pattern.intentTerms.any { normalizedQuery.contains(it) } -> 0
                combined.contains(pattern.term) -> pattern.penalty + 25
                else -> 0
            }
        }

        return maxOf(titleBoost, metadataBoost)
    }

    fun likelyNovelBoost(
        query: String,
        title: String,
        author: String?,
        editionCount: Int = 0,
        ebookCount: Int = 0,
        dominantAuthors: Set<String> = emptySet(),
    ): Int {
        val normalizedQuery = comparableQueryForTitle(query, title)
        val normalizedTitle = comparableTitleForQuery(query, title)
        val normalizedAuthor = normalize(author.orEmpty())
        val queryTokens = significantTokens(normalizedQuery)
        val titleTokens = normalizedTitle.split(" ").filter { it.isNotBlank() }
        val hasNovelTitleSignal = titleTokens.size > queryTokens.size ||
            NOVEL_SUBTITLE_PATTERNS.any { it.containsMatchIn(normalizedTitle) } ||
            SERIES_NUMBER_PATTERNS.any { it.containsMatchIn(normalizedTitle) } ||
            SERIES_NOVEL_PATTERNS.any { it.containsMatchIn(normalizedTitle) }
        val matchesDominantAuthor = authorMatchesAny(normalizedAuthor, dominantAuthors)

        if (queryTokens.isEmpty()) return 0
        if (secondaryResultPenalty(query, title, author) > 0) return 0
        if (normalizedTitle == normalizedQuery) return 0
        if (
            !containsAllQueryTokens(normalizedTitle, normalizedQuery) &&
            !(matchesDominantAuthor && queryTokens.size == 1 && hasNovelTitleSignal)
        ) return 0

        return listOf(
            if (titleTokens.size > queryTokens.size) 45 else 0,
            if (NOVEL_SUBTITLE_PATTERNS.any { it.containsMatchIn(normalizedTitle) }) 95 else 0,
            if (SERIES_NUMBER_PATTERNS.any { it.containsMatchIn(normalizedTitle) }) 65 else 0,
            if (SERIES_NOVEL_PATTERNS.any { it.containsMatchIn(normalizedTitle) }) 80 else 0,
            if (matchesDominantAuthor) 75 else 0,
            if (editionCount >= 20) 35 else if (editionCount >= 8) 20 else 0,
            if (ebookCount >= 5) 20 else if (ebookCount >= 2) 10 else 0,
        ).sum().coerceAtMost(260)
    }

    fun broadSeriesTitlePenalty(query: String, title: String): Int {
        val rawComparableQuery = comparableQueryForTitleWithoutBroadTrim(query, title)
        val normalizedQuery = trimBroadSeriesQueryModifiers(rawComparableQuery)
        val normalizedTitle = comparableTitleForQuery(query, title)
        val queryAsksForSecondaryIntent = queryAsksForSecondaryIntent(rawComparableQuery)

        return when {
            normalizedQuery == rawComparableQuery -> 0
            queryAsksForSecondaryIntent -> 0
            NOVEL_SUBTITLE_PATTERNS.any { it.containsMatchIn(normalizedTitle) } -> 0
            normalizedTitle == normalizedQuery -> 180
            normalizedTitle == rawComparableQuery -> 180
            else -> 0
        }
    }

    fun inferDominantAuthors(query: String, candidates: List<AuthorEvidence>): Set<String> {
        val normalizedQuery = trimBroadSeriesQueryModifiers(normalize(query))
        if (significantTokens(normalizedQuery).isEmpty()) return emptySet()
        if (queryAsksForSecondaryIntent(normalizedQuery)) return emptySet()

        val scores = mutableMapOf<String, Int>()
        val workCounts = mutableMapOf<String, Int>()
        candidates.forEach { candidate ->
            val authorKeys = authorKeys(candidate.author)
            if (authorKeys.isEmpty()) return@forEach
            if (secondaryResultPenalty(query, candidate.title, candidate.author) > 0) return@forEach
            if (translationPenalty(query, candidate.title) > 0) return@forEach

            val normalizedTitle = comparableTitleForQuery(query, candidate.title)
            val titleEvidence = primaryTitleEvidenceScore(normalizedQuery, normalizedTitle)
            if (titleEvidence <= 0) return@forEach

            val qualityEvidence =
                if (candidate.editionCount >= 20) 2 else if (candidate.editionCount >= 8) 1 else 0
            val ebookEvidence = if (candidate.ebookCount >= 5) 1 else 0
            authorKeys.forEach { author ->
                scores[author] = scores.getOrDefault(author, 0) + titleEvidence + qualityEvidence + ebookEvidence
                workCounts[author] = workCounts.getOrDefault(author, 0) + 1
            }
        }

        val sorted = scores.entries
            .filter { (author, score) -> score >= 5 && workCounts.getOrDefault(author, 0) >= 2 }
            .sortedByDescending { it.value }
        val leader = sorted.firstOrNull() ?: return emptySet()
        val runnerUpScore = sorted.getOrNull(1)?.value ?: 0

        return when {
            leader.value < runnerUpScore + 2 -> emptySet()
            else -> setOf(leader.key)
        }
    }

    fun dominantAuthorBoost(author: String?, dominantAuthors: Set<String>): Int =
        if (authorMatchesAny(normalize(author.orEmpty()), dominantAuthors)) 70 else 0

    fun dominantAuthorMismatchPenalty(
        query: String,
        title: String,
        author: String?,
        dominantAuthors: Set<String>,
    ): Int {
        if (dominantAuthors.isEmpty()) return 0
        val normalizedQuery = comparableQueryForTitle(query, title)
        val normalizedTitle = comparableTitleForQuery(query, title)
        if (primaryTitleEvidenceScore(normalizedQuery, normalizedTitle) <= 0) return 0
        return if (authorMatchesAny(normalize(author.orEmpty()), dominantAuthors)) 0 else 85
    }

    fun missingQueryTitlePenalty(query: String, title: String): Int {
        val normalizedQuery = normalizeSecondaryIntentAliases(comparableQueryForTitle(query, title))
        val normalizedTitle = normalizeSecondaryIntentAliases(comparableTitleForQuery(query, title))
        if (significantTokens(normalizedQuery).isEmpty()) return 0
        return if (containsAllQueryTokens(normalizedTitle, normalizedQuery)) 0 else 140
    }

    fun translationPenalty(query: String, title: String): Int {
        val normalizedQuery = normalize(query)
        val normalizedTitle = normalize(title)
        if (TRANSLATION_MARKERS.none { normalizedTitle.contains(it) }) return 0
        return if (TRANSLATION_MARKERS.any { normalizedQuery.contains(it) }) 0 else 90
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

    private fun primaryTitleEvidenceScore(normalizedQuery: String, normalizedTitle: String): Int {
        if (normalizedQuery.isBlank()) return 0
        if (!containsAllQueryTokens(normalizedTitle, normalizedQuery)) return 0

        return listOf(
            if (normalizedTitle == normalizedQuery) 2 else 0,
            if (normalizedTitle.startsWith(normalizedQuery)) 3 else 0,
            if (normalizedTitle.contains(normalizedQuery)) 2 else 0,
            if (NOVEL_SUBTITLE_PATTERNS.any { it.containsMatchIn(normalizedTitle) }) 2 else 0,
            if (SERIES_NUMBER_PATTERNS.any { it.containsMatchIn(normalizedTitle) }) 2 else 0,
            if (SERIES_NOVEL_PATTERNS.any { it.containsMatchIn(normalizedTitle) }) 2 else 0,
        ).sum()
    }

    private fun authorKeys(author: String?): List<String> =
        author.orEmpty()
            .split(AUTHOR_SEPARATORS)
            .map { normalize(it) }
            .filter { it.isNotBlank() && it != "unknown author" }

    private fun authorMatchesAny(normalizedAuthor: String, dominantAuthors: Set<String>): Boolean =
        dominantAuthors.any { dominant ->
            normalizedAuthor == dominant || normalizedAuthor.contains(dominant)
        }

    private fun normalizeSecondaryIntentAliases(normalizedText: String): String =
        normalizedText
            .replace("boxed set", "box set")
            .replace("colouring", "coloring")
            .replace("encyclopaedia", "encyclopedia")

    private fun comparableQueryForTitleWithoutBroadTrim(query: String, title: String): String {
        val normalizedQuery = normalize(query)
        val normalizedTitle = normalize(title)
        return when {
            isHarryPotterBookOneAlias(normalizedQuery, normalizedTitle) ->
                normalizedQuery.replaceToken("philosopher", "sorcerer")
            else -> normalizedQuery
        }
    }

    private fun trimBroadSeriesQueryModifiers(
        normalizedText: String,
        exactTitle: String? = null,
    ): String {
        if (queryAsksForSecondaryIntent(normalizedText)) return normalizedText
        if (exactTitle == normalizedText && !hasGenericBroadSeriesSuffix(normalizedText)) return normalizedText

        val tokens = normalizedText.split(" ").filter { it.isNotBlank() }.toMutableList()
        while (tokens.lastOrNull()?.let { it in BROAD_SERIES_QUERY_MODIFIERS } == true) {
            tokens.removeAt(tokens.lastIndex)
        }
        return tokens.joinToString(" ").ifBlank { normalizedText }
    }

    private fun hasGenericBroadSeriesSuffix(normalizedText: String): Boolean {
        val tokens = normalizedText.split(" ").filter { it.isNotBlank() }
        if (tokens.lastOrNull() !in BROAD_SERIES_QUERY_MODIFIERS) return false

        return tokens.dropLast(1).any { it.length > 2 }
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

    fun queryAsksForSecondaryIntent(query: String): Boolean {
        val normalizedQuery = normalize(query)
        return SECONDARY_PATTERNS.any { pattern ->
            pattern.intentTerms.any { normalizedQuery.contains(it) }
        }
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
        "complete series",
        "books collection",
        "series collection",
        "boxed set",
        "box set",
        "trilogy",
        "saga",
        "exhibition",
        "artifact vault",
        "pop up guide",
        "cross stitch",
        "points de croix",
        "guide to hogwarts",
        "unofficial",
        "sparknotes",
        "spark notes",
        "bookcaps",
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
        "bookcaps",
    )

    private val LOW_VALUE_AUTHORS = listOf(
        "various artists",
        "john williams",
        "delta education",
        "sparknotes",
        "spark notes",
        "bookcaps",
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
        "bookcaps",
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
        "complete series",
        "book series",
        "omnibus",
        "bundle",
        "trilogy",
    )
    private val BROAD_SERIES_QUERY_MODIFIERS = setOf("series", "saga")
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
        SecondaryPattern("bookcaps", guideIntent, penalty = 220),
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
        SecondaryPattern("boxed collection", collectionIntent, penalty = 170),
        SecondaryPattern("trilogy", collectionIntent, penalty = 160),
        SecondaryPattern("complete collection", collectionIntent, penalty = 170),
        SecondaryPattern("complete series", collectionIntent, penalty = 190),
        SecondaryPattern("books collection", collectionIntent, penalty = 190),
        SecondaryPattern("series collection", collectionIntent, penalty = 190),
        SecondaryPattern("collection", collectionIntent, penalty = 140, titleOnly = true),
        SecondaryPattern("book series", collectionIntent, penalty = 150),
        SecondaryPattern("saga", collectionIntent, penalty = 150),
        SecondaryPattern("omnibus", collectionIntent, penalty = 150),
        SecondaryPattern("bundle", collectionIntent, penalty = 150),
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
        SecondaryPattern("bookcaps", guideIntent, penalty = 220),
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
        SecondaryPattern("bookcaps", guideIntent, penalty = 220),
    )

    private val NOVEL_SUBTITLE_PATTERNS = listOf(
        Regex("\\band the\\b"),
        Regex("\\bthe [a-z0-9]+ of\\b"),
        Regex("\\bof the\\b"),
    )

    private val SERIES_NOVEL_PATTERNS = listOf(
        Regex("\\ba [a-z0-9]+ novel\\b"),
        Regex("\\ban [a-z0-9]+ novel\\b"),
        Regex("\\b[a-z0-9]+ novel\\b"),
    )

    private val SERIES_NUMBER_PATTERNS = listOf(
        Regex("\\bbook (one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\b"),
        Regex("\\bvolume (one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\b"),
        Regex("\\bvol (one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\b"),
        Regex("\\b#\\d+\\b"),
    )

    private val TRANSLATION_MARKERS = listOf(
        "segunda era",
        "edicion",
        "edicion especial",
        "edicion coleccionista",
        "edicion limitada",
        "edici n",
        "edici n especial",
        "spanish edition",
        "edition espagnole",
        "edizione",
        "italian edition",
        "deutsche ausgabe",
        "german edition",
        "french edition",
        "francais",
        "fran ais",
    )
}
