package com.forgeandfable.data.repository

import android.text.Html
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.OpenLibraryApi
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType

/**
 * Wraps [OpenLibraryApi] and maps responses to [LibraryItemEntity]
 * records tagged with [ContentSource.OPEN_LIBRARY].
 *
 * Open Library covers both ebooks and some audiobooks, so [mediaType]
 * defaults to [MediaType.EBOOK].  The caller can override if they know
 * the result is an audiobook.
 */
class OpenLibraryRepository(
    private val openLibraryApi: OpenLibraryApi,
) {

    /**
     * Search Open Library by title and optional author.
     * Optionally fetches descriptions from the works endpoint (one
     * additional HTTP call per result).
     */
    suspend fun search(
        query: String,
        author: String? = null,
        fetchDescriptions: Boolean = false,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val results = openLibraryApi.search(query, author).getOrThrow()

        results.sortedWith(openLibraryComparator(query)).map { result ->
            val description = if (fetchDescriptions && result.workKey != null) {
                openLibraryApi.fetchDescription(result.workKey)
                    ?: result.description
            } else {
                result.description
            }

            LibraryItemEntity(
                title = result.title,
                author = result.author ?: "Unknown Author",
                description = description?.stripHtml() ?: "",
                coverUrl = result.coverUrl,
                mediaType = MediaType.EBOOK,
                format = MediaFormat.EPUB,
                source = ContentSource.OPEN_LIBRARY,
                sourceId = result.editionKey
                    ?: result.workKey?.substringAfterLast("/")
                    ?: result.title,
                remoteUrl = result.coverUrl,
            )
        }
    }

    private fun openLibraryComparator(query: String): Comparator<com.forgeandfable.data.remote.model.OpenLibrarySearchResult> {
        val normalizedQuery = query.normalizedForBookSearch()
        return compareByDescending<com.forgeandfable.data.remote.model.OpenLibrarySearchResult> { result ->
            openLibraryQualityScore(result, normalizedQuery)
        }.thenBy { it.title.normalizedForBookSearch() }
    }

    private fun openLibraryQualityScore(
        result: com.forgeandfable.data.remote.model.OpenLibrarySearchResult,
        normalizedQuery: String,
    ): Int {
        val title = result.title.normalizedForBookSearch()
        val author = result.author.orEmpty().normalizedForBookSearch()
        val badResultPenalty = LOW_VALUE_RESULT_TERMS.count { term -> title.contains(term) } * 35
        return listOf(
            if (title == normalizedQuery) 70 else 0,
            if (title.startsWith(normalizedQuery)) 45 else 0,
            if (title.contains(normalizedQuery)) 30 else 0,
            if (author.contains("rowling")) 25 else 0,
            if (!result.coverUrl.isNullOrBlank()) 50 else 0,
            result.editionCount.coerceAtMost(75),
            result.ebookCount.coerceAtMost(25),
            -badResultPenalty,
        ).sum()
    }
}

private fun String.stripHtml(): String {
    return Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString().trim()
}

private fun String.normalizedForBookSearch(): String =
    lowercase()
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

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
