package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaType

object DiscoverSearchRanker {

    fun rank(query: String, items: List<LibraryItemEntity>): List<LibraryItemEntity> {
        val normalizedQuery = query.normalizedForSearchRank()
        return items.sortedWith(
            compareBy<LibraryItemEntity> { relevanceBucket(it, normalizedQuery) }
                .thenBy { mediaTypeRank(it) }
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
            author.contains(normalizedQuery) -> AUTHOR_CONTAINS
            else -> NON_MATCH
        }
    }

    private fun mediaTypeRank(item: LibraryItemEntity): Int =
        when (item.mediaType) {
            MediaType.AUDIOBOOK -> 0
            else -> 1
        }

    private fun String.hasTokenPhrase(normalizedQuery: String): Boolean =
        normalizedQuery.isNotBlank() && " $this ".contains(" $normalizedQuery ")

    private fun String.normalizedForSearchRank(): String =
        lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    private const val EXACT_TITLE = 0
    private const val TITLE_STARTS_WITH = 1
    private const val TITLE_TOKEN_PHRASE = 1 + 1
    private const val TITLE_CONTAINS = 3
    private const val AUTHOR_CONTAINS = 3 + 1
    private const val NON_MATCH = 5
}
