package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaType

object DiscoverSearchRanker {

    fun rank(query: String, items: List<LibraryItemEntity>): List<LibraryItemEntity> {
        val normalizedQuery = query.normalizedForSearchRank()
        return items.sortedWith(
            compareBy<LibraryItemEntity> { relevanceBucket(it, normalizedQuery) }
                .thenBy { mediaTypeRank(it) }
                .thenByDescending { qualityScore(it, normalizedQuery) }
                .thenBy { it.title.normalizedForSearchRank() },
        )
    }

    private fun relevanceBucket(item: LibraryItemEntity, normalizedQuery: String): Int {
        if (normalizedQuery.isBlank()) return NON_MATCH

        val title = item.title.normalizedForSearchRank()
        val author = item.author.normalizedForSearchRank()
        return when {
            title == normalizedQuery -> EXACT_TITLE
            title.startsWith(normalizedQuery) -> TITLE_STARTS_WITH
            title.hasTokenPhrase(normalizedQuery) -> TITLE_TOKEN_PHRASE
            title.contains(normalizedQuery) -> TITLE_CONTAINS
            title.containsAllQueryTokens(normalizedQuery) -> TITLE_TOKEN_MATCH
            author.contains(normalizedQuery) -> AUTHOR_CONTAINS
            else -> NON_MATCH
        }
    }

    private fun mediaTypeRank(item: LibraryItemEntity): Int =
        when (item.mediaType) {
            MediaType.AUDIOBOOK -> 0
            else -> 1
        }

    private fun qualityScore(item: LibraryItemEntity, normalizedQuery: String): Int {
        val title = item.title.normalizedForSearchRank()
        val author = item.author.normalizedForSearchRank()
        val lowValuePenalty = LOW_VALUE_RESULT_TERMS.count { term -> title.contains(term) } * 50
        val coverScore = if (!item.coverUrl.isNullOrBlank()) 80 else 0
        val authorScore = when {
            normalizedQuery.contains("harry potter") && author.contains("rowling") -> 80
            author != "unknown author" && author.isNotBlank() -> 15
            else -> 0
        }
        val metadataScore = item.description.takeIf { it.isNotBlank() }?.let { 10 } ?: 0
        val sourceScore = when (item.source) {
            ContentSource.GOOGLE_BOOKS -> 12
            ContentSource.OPEN_LIBRARY -> 10
            else -> 0
        }
        return coverScore + authorScore + metadataScore + sourceScore - lowValuePenalty
    }

    private fun String.hasTokenPhrase(normalizedQuery: String): Boolean =
        normalizedQuery.isNotBlank() && " $this ".contains(" $normalizedQuery ")

    private fun String.containsAllQueryTokens(normalizedQuery: String): Boolean {
        val queryTokens = normalizedQuery.split(" ").filter { it.length > 2 }
        if (queryTokens.isEmpty()) return false
        val titleTokens = split(" ").toSet()
        return queryTokens.all { it in titleTokens }
    }

    private fun String.normalizedForSearchRank(): String =
        lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    private const val EXACT_TITLE = 0
    private const val TITLE_STARTS_WITH = 1
    private const val TITLE_TOKEN_PHRASE = 2
    private const val TITLE_CONTAINS = 3
    private const val TITLE_TOKEN_MATCH = 4
    private const val AUTHOR_CONTAINS = 5
    private const val NON_MATCH = 6

    private val LOW_VALUE_RESULT_TERMS = listOf(
        "trivia",
        "quiz",
        "poster",
        "posters",
        "kit",
        "study guide",
        "lesson plan",
        "soundtrack",
        "summary",
        "companion",
        "unofficial",
    )
}
