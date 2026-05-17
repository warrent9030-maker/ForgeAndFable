package com.forgeandfable.data.repository

import android.text.Html
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.AudibleApi
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType

/**
 * Wraps [AudibleApi] and maps Audnexus/Audible responses to
 * [LibraryItemEntity] records tagged with [ContentSource.AUDIBLE].
 */
class AudibleRepository(
    private val audibleApi: AudibleApi,
) {

    /**
     * Search Audible for books matching [query].
     *
     * @param query  Free-text title (or an ASIN for direct lookup).
     * @param author Optional author to narrow the search.
     * @param region Region code (us, uk, de, …). Defaults to "us".
     * @return List of [LibraryItemEntity] with [ContentSource.AUDIBLE].
     */
    suspend fun search(
        query: String,
        author: String? = null,
        region: String = "us",
    ): Result<List<LibraryItemEntity>> = runCatching {
        val results = audibleApi.search(query, author, region).getOrThrow()
        results.map { it.toLibraryItemEntity() }
    }

    /**
     * Fetch trending audiobooks from Audible.
     */
    suspend fun fetchTrending(limit: Int = 10): Result<List<LibraryItemEntity>> = runCatching {
        val results = audibleApi.fetchTrending(limit = limit).getOrThrow()
        results.map { it.toLibraryItemEntity() }
    }

    /**
     * Fetch new release audiobooks from Audible.
     */
    suspend fun fetchNewReleases(limit: Int = 10): Result<List<LibraryItemEntity>> = runCatching {
        val results = audibleApi.fetchNewReleases(limit = limit).getOrThrow()
        results.map { it.toLibraryItemEntity() }
    }

    /**
     * Direct ASIN lookup — fetch a single book by its Audible ASIN.
     */
    suspend fun lookupByAsin(
        asin: String,
        region: String = "us",
    ): LibraryItemEntity? {
        val result = audibleApi.fetchBookByAsin(asin, region) ?: return null
        return result.toLibraryItemEntity()
    }

    // ── Mapping ───────────────────────────────────────────────────

    private fun com.forgeandfable.data.remote.model.AudibleSearchResult.toLibraryItemEntity() =
        LibraryItemEntity(
            title = title,
            author = author ?: "Unknown Author",
            description = description?.stripHtml() ?: "",
            coverUrl = coverUrl,
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.AUDIBLE,
            sourceId = asin,
            durationMs = (durationMin ?: 0) * 60_000L,
            remoteUrl = coverUrl,
        )
}

private fun String.stripHtml(): String {
    return Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString().trim()
}
