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

        results.map { result ->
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

private fun String.stripHtml(): String {
    return Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString().trim()
}
