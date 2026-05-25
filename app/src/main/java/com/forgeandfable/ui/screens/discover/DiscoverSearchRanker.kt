package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.BookSearchRanking

object DiscoverSearchRanker {

    fun rank(query: String, items: List<LibraryItemEntity>): List<LibraryItemEntity> {
        val dominantAuthors = BookSearchRanking.inferDominantAuthors(
            query = query,
            candidates = items.map {
                BookSearchRanking.AuthorEvidence(
                    title = it.title,
                    author = it.author,
                )
            },
        )
        val broadSeriesMissingQueryEvidence = hasBroadSeriesMissingQueryNovelEvidence(
            query = query,
            items = items,
            dominantAuthors = dominantAuthors,
        )
        return items.sortedWith(
            compareBy<LibraryItemEntity> {
                relevanceBucket(it, query, dominantAuthors, broadSeriesMissingQueryEvidence)
            }
                .thenBy { mediaTypeRank(it) }
                .thenBy {
                    broadSeriesDominantAuthorNovelRank(
                        it,
                        query,
                        dominantAuthors,
                        broadSeriesMissingQueryEvidence,
                    )
                }
                .thenBy {
                    broadSeriesMissingQueryNovelTitle(
                        it,
                        query,
                        dominantAuthors,
                        broadSeriesMissingQueryEvidence,
                    )
                }
                .thenByDescending { qualityScore(it, query, dominantAuthors) }
                .thenBy { BookSearchRanking.normalize(it.title) },
        )
    }

    private fun relevanceBucket(
        item: LibraryItemEntity,
        query: String,
        dominantAuthors: Set<String>,
        broadSeriesMissingQueryEvidence: Boolean,
    ): Int {
        val normalizedQuery = BookSearchRanking.comparableQueryForTitle(query, item.title)
        if (normalizedQuery.isBlank()) return NON_MATCH

        val title = BookSearchRanking.comparableTitleForQuery(query, item.title)
        val author = BookSearchRanking.normalize(item.author)
        val bucket = when {
            title == normalizedQuery -> EXACT_TITLE
            title.startsWith(normalizedQuery) -> TITLE_STARTS_WITH
            title.hasTokenPhrase(normalizedQuery) -> TITLE_TOKEN_PHRASE
            title.contains(normalizedQuery) -> TITLE_CONTAINS
            BookSearchRanking.containsAllQueryTokens(title, normalizedQuery) -> TITLE_TOKEN_MATCH
            author.contains(normalizedQuery) -> AUTHOR_CONTAINS
            else -> NON_MATCH
        }
        return when {
            broadSeriesMissingQueryEvidence &&
                bucket < TITLE_TOKEN_MATCH &&
                isBroadSeriesSubtitleOnlyMatch(item, query, normalizedQuery, title, dominantAuthors) -> TITLE_TOKEN_MATCH
            broadSeriesMissingQueryEvidence &&
                bucket == NON_MATCH &&
                BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors) > 0 &&
                BookSearchRanking.likelyNovelBoost(
                    query = query,
                    title = item.title,
                    author = item.author,
                    dominantAuthors = dominantAuthors,
                ) > 0 -> TITLE_TOKEN_MATCH
            bucket < NON_MATCH && isLowValueResult(item, query) -> LOW_VALUE_MATCH
            bucket < TITLE_TOKEN_MATCH && BookSearchRanking.broadSeriesTitlePenalty(query, item.title) > 0 ->
                TITLE_TOKEN_MATCH
            bucket == EXACT_TITLE &&
                dominantAuthors.isNotEmpty() &&
                BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors) == 0 -> TITLE_TOKEN_MATCH
            else -> bucket
        }
    }

    private fun broadSeriesDominantAuthorNovelRank(
        item: LibraryItemEntity,
        query: String,
        dominantAuthors: Set<String>,
        broadSeriesMissingQueryEvidence: Boolean,
    ): Int {
        if (!broadSeriesMissingQueryEvidence) return 0
        if (!isBroadSingleTokenSeriesQuery(query, item.title, dominantAuthors)) return 0
        if (BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors) == 0) return 2
        if (
            BookSearchRanking.likelyNovelBoost(
                query = query,
                title = item.title,
                author = item.author,
                dominantAuthors = dominantAuthors,
            ) <= 0
        ) return 2

        val normalizedQuery = BookSearchRanking.comparableQueryForTitle(query, item.title)
        val title = BookSearchRanking.comparableTitleForQuery(query, item.title)
        return if (BookSearchRanking.containsAllQueryTokens(title, normalizedQuery)) 1 else 0
    }

    private fun broadSeriesMissingQueryNovelTitle(
        item: LibraryItemEntity,
        query: String,
        dominantAuthors: Set<String>,
        broadSeriesMissingQueryEvidence: Boolean,
    ): String {
        if (!broadSeriesMissingQueryEvidence) return ""
        if (!isBroadSingleTokenSeriesQuery(query, item.title, dominantAuthors)) return ""
        if (BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors) == 0) return ""
        if (
            BookSearchRanking.likelyNovelBoost(
                query = query,
                title = item.title,
                author = item.author,
                dominantAuthors = dominantAuthors,
            ) <= 0
        ) return ""
        if (broadSeriesDominantAuthorNovelRank(item, query, dominantAuthors, broadSeriesMissingQueryEvidence) != 0) {
            return ""
        }

        return BookSearchRanking.normalize(item.title)
            .removePrefix("the ")
            .removePrefix("a ")
            .removePrefix("an ")
    }

    private fun hasBroadSeriesMissingQueryNovelEvidence(
        query: String,
        items: List<LibraryItemEntity>,
        dominantAuthors: Set<String>,
    ): Boolean {
        if (dominantAuthors.isEmpty()) return false
        if (BookSearchRanking.queryAsksForSecondaryIntent(query)) return false

        if (
            items.none {
                BookSearchRanking.comparableQueryForTitle(query, it.title)
                    .split(" ")
                    .filter { token -> token.length > 2 }
                    .size == 1
            }
        ) return false

        val missingQueryNovelTitles = mutableSetOf<String>()
        val explicitSeriesNovelTitles = mutableSetOf<String>()
        items.forEach { item ->
            if (BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors) == 0) return@forEach
            if (BookSearchRanking.secondaryResultPenalty(query, item.title, item.author, item.description, item.sourceId) > 0) {
                return@forEach
            }
            if (BookSearchRanking.translationPenalty(query, item.title) > 0) return@forEach

            val comparableQuery = BookSearchRanking.comparableQueryForTitle(query, item.title)
            if (comparableQuery.split(" ").filter { it.length > 2 }.size != 1) return@forEach

            val title = BookSearchRanking.comparableTitleForQuery(query, item.title)
            val likelyNovelBoost = BookSearchRanking.likelyNovelBoost(
                query = query,
                title = item.title,
                author = item.author,
                dominantAuthors = dominantAuthors,
            )
            if (likelyNovelBoost <= 0) return@forEach

            val normalizedTitle = BookSearchRanking.normalize(item.title)
            if (BookSearchRanking.containsAllQueryTokens(title, comparableQuery)) {
                if (hasExplicitSeriesCorpusMarker(normalizedTitle, comparableQuery)) {
                    explicitSeriesNovelTitles += normalizedTitle
                }
            } else {
                missingQueryNovelTitles += normalizedTitle
            }
        }

        return missingQueryNovelTitles.size >= 2 && explicitSeriesNovelTitles.size >= 2
    }

    private fun hasExplicitSeriesCorpusMarker(normalizedTitle: String, normalizedQuery: String): Boolean {
        val escapedQuery = Regex.escape(normalizedQuery)
        return Regex("\\b(?:book|volume|vol) (?:one|two|three|four|five|six|seven|eight|nine|ten|\\d+) of $escapedQuery\\b")
            .containsMatchIn(normalizedTitle) ||
            Regex("\\b$escapedQuery novel\\b").containsMatchIn(normalizedTitle)
    }

    private fun mediaTypeRank(item: LibraryItemEntity): Int =
        when (item.mediaType) {
            MediaType.AUDIOBOOK -> 0
            else -> 1
        }

    private fun qualityScore(
        item: LibraryItemEntity,
        query: String,
        dominantAuthors: Set<String>,
    ): Int {
        val normalizedQuery = BookSearchRanking.comparableQueryForTitle(query, item.title)
        val title = BookSearchRanking.comparableTitleForQuery(query, item.title)
        val author = BookSearchRanking.normalize(item.author)
        val secondaryPenalty = BookSearchRanking.secondaryResultPenalty(
            query,
            item.title,
            item.author,
            item.description,
            item.sourceId,
        )
        val coverScore = if (!item.coverUrl.isNullOrBlank()) 80 else 0
        val authorScore = when {
            author != "unknown author" && author.isNotBlank() -> 15
            else -> 0
        }
        val dominantAuthorBoost = BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors)
        val missingQueryTitlePenalty = BookSearchRanking.missingQueryTitlePenalty(query, item.title)
        val titleScore = when {
            title == normalizedQuery -> 80
            title.startsWith(normalizedQuery) -> 55
            title.contains(normalizedQuery) -> 35
            BookSearchRanking.containsAllQueryTokens(title, normalizedQuery) -> 25
            else -> 0
        }
        val metadataScore = item.description.takeIf { it.isNotBlank() }?.let { 10 } ?: 0
        val sourceScore = when (item.source) {
            ContentSource.GOOGLE_BOOKS -> 12
            ContentSource.OPEN_LIBRARY -> 10
            else -> 0
        }
        return BookSearchRanking.canonicalSeriesBoost(query, item.title, item.author) +
            dominantAuthorBoost +
            BookSearchRanking.likelyNovelBoost(
                query = query,
                title = item.title,
                author = item.author,
                dominantAuthors = dominantAuthors,
            ) + titleScore + coverScore + authorScore + metadataScore + sourceScore -
            BookSearchRanking.broadSeriesTitlePenalty(query, item.title) -
            BookSearchRanking.translationPenalty(query, item.title) -
            missingQueryTitlePenalty.coerceAtMost(if (dominantAuthorBoost > 0) 45 else 140) -
            BookSearchRanking.dominantAuthorMismatchPenalty(
                query = query,
                title = item.title,
                author = item.author,
                dominantAuthors = dominantAuthors,
            ) -
            secondaryPenalty
    }

    private fun String.hasTokenPhrase(normalizedQuery: String): Boolean =
        normalizedQuery.isNotBlank() && " $this ".contains(" $normalizedQuery ")

    private fun isLowValueResult(item: LibraryItemEntity, query: String): Boolean =
        BookSearchRanking.secondaryResultPenalty(
            query,
            item.title,
            item.author,
            item.description,
            item.sourceId,
        ) > 0

    private fun isBroadSeriesSubtitleOnlyMatch(
        item: LibraryItemEntity,
        query: String,
        normalizedQuery: String,
        title: String,
        dominantAuthors: Set<String>,
    ): Boolean {
        if (!isBroadSingleTokenSeriesQuery(query, item.title, dominantAuthors)) return false
        if (BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors) == 0) return false
        if (!BookSearchRanking.containsAllQueryTokens(title, normalizedQuery)) return false
        if (title == normalizedQuery || title.startsWith(normalizedQuery)) return false
        if (!normalizedSubtitle(item.title).hasTokenPhrase(normalizedQuery)) return false

        return BookSearchRanking.likelyNovelBoost(
            query = query,
            title = item.title,
            author = item.author,
            dominantAuthors = dominantAuthors,
        ) > 0
    }

    private fun isBroadSingleTokenSeriesQuery(
        query: String,
        title: String,
        dominantAuthors: Set<String>,
    ): Boolean {
        if (dominantAuthors.isEmpty()) return false
        if (BookSearchRanking.queryAsksForSecondaryIntent(query)) return false

        val significantTokens = BookSearchRanking.comparableQueryForTitle(query, title)
            .split(" ")
            .filter { it.length > 2 }
        return significantTokens.size == 1
    }

    private fun normalizedSubtitle(title: String): String =
        title.split(":")
            .drop(1)
            .joinToString(" ")
            .let { BookSearchRanking.normalize(it) }

    private const val EXACT_TITLE = 0
    private const val TITLE_STARTS_WITH = 1
    private const val TITLE_TOKEN_PHRASE = 2
    private const val TITLE_CONTAINS = 3
    private const val TITLE_TOKEN_MATCH = 4
    private const val LOW_VALUE_MATCH = 5
    private const val AUTHOR_CONTAINS = 6
    private const val NON_MATCH = 7

}
