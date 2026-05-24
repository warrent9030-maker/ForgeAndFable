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
        return items.sortedWith(
            compareBy<LibraryItemEntity> { relevanceBucket(it, query, dominantAuthors) }
                .thenBy { mediaTypeRank(it) }
                .thenByDescending { qualityScore(it, query, dominantAuthors) }
                .thenBy { BookSearchRanking.normalize(it.title) },
        )
    }

    private fun relevanceBucket(
        item: LibraryItemEntity,
        query: String,
        dominantAuthors: Set<String>,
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
            bucket == NON_MATCH &&
                BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors) > 0 &&
                BookSearchRanking.likelyNovelBoost(
                    query = query,
                    title = item.title,
                    author = item.author,
                    dominantAuthors = dominantAuthors,
                ) > 0 -> TITLE_TOKEN_MATCH
            bucket < NON_MATCH && isLowValueResult(item, query) -> LOW_VALUE_MATCH
            bucket == EXACT_TITLE &&
                dominantAuthors.isNotEmpty() &&
                BookSearchRanking.dominantAuthorBoost(item.author, dominantAuthors) == 0 -> TITLE_TOKEN_MATCH
            bucket == EXACT_TITLE && BookSearchRanking.broadSeriesTitlePenalty(query, item.title) > 0 -> TITLE_TOKEN_MATCH
            else -> bucket
        }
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

    private const val EXACT_TITLE = 0
    private const val TITLE_STARTS_WITH = 1
    private const val TITLE_TOKEN_PHRASE = 2
    private const val TITLE_CONTAINS = 3
    private const val TITLE_TOKEN_MATCH = 4
    private const val LOW_VALUE_MATCH = 5
    private const val AUTHOR_CONTAINS = 6
    private const val NON_MATCH = 7

}
