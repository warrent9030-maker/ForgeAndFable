package com.forgeandfable.data.repository

import android.text.Html
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.OpenLibraryApi
import com.forgeandfable.data.remote.model.OpenLibrarySearchResult
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.BookSearchRanking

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

        rankOpenLibraryResultsForSearch(query, results).map { result ->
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

}

internal fun rankOpenLibraryResultsForSearch(
    query: String,
    results: List<OpenLibrarySearchResult>,
): List<OpenLibrarySearchResult> =
    results.sortedWith(openLibraryComparator(query))

private fun openLibraryComparator(query: String): Comparator<OpenLibrarySearchResult> {
    return compareByDescending<OpenLibrarySearchResult> { result ->
        openLibraryQualityScore(result, query)
    }.thenBy { it.title.normalizedForBookSearch() }
}

private fun openLibraryQualityScore(
    result: OpenLibrarySearchResult,
    query: String,
): Int {
    val normalizedQuery = BookSearchRanking.comparableQueryForTitle(query, result.title)
    val title = BookSearchRanking.comparableTitleForQuery(query, result.title)
    val author = result.author.orEmpty().normalizedForBookSearch()
    val secondaryPenalty = BookSearchRanking.secondaryResultPenalty(
        query,
        result.title,
        result.author,
        result.publisher,
        result.description,
    )
    return listOf(
        BookSearchRanking.canonicalSeriesBoost(query, result.title, result.author),
        if (title == normalizedQuery) 90 else 0,
        if (title.startsWith(normalizedQuery)) 60 else 0,
        if (title.contains(normalizedQuery)) 40 else 0,
        if (BookSearchRanking.containsAllQueryTokens(title, normalizedQuery)) 35 else 0,
        BookSearchRanking.likelyNovelBoost(
            query = query,
            title = result.title,
            author = result.author,
            editionCount = result.editionCount,
            ebookCount = result.ebookCount,
        ),
        if (author.contains("rowling")) 25 else 0,
        if (!result.coverUrl.isNullOrBlank()) 50 else 0,
        result.editionCount.coerceAtMost(75),
        result.ebookCount.coerceAtMost(25),
        -BookSearchRanking.broadSeriesTitlePenalty(query, result.title),
        -secondaryPenalty,
    ).sum()
}

private fun String.stripHtml(): String {
    return Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString().trim()
}

private fun String.normalizedForBookSearch(): String =
    BookSearchRanking.normalize(this)
