package com.forgeandfable.data.repository

import android.text.Html
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.AudibleApi
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.PlayerChapter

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
     * Fetch popular audiobooks from Audible.
     * Optional [genre] scopes BestSellers to that genre keyword.
     */
    suspend fun fetchTrending(
        limit: Int = 10,
        genre: String? = null,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val results = audibleApi.fetchTrending(limit = limit, genre = genre).getOrThrow()
        results.map { it.toLibraryItemEntity() }
    }

    /**
     * Fetch new release audiobooks from Audible.
     * Optional [genre] scopes newest releases to that genre keyword.
     */
    suspend fun fetchNewReleases(
        limit: Int = 10,
        genre: String? = null,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val results = audibleApi.fetchNewReleases(limit = limit, genre = genre).getOrThrow()
        results.map { it.toLibraryItemEntity() }
    }

    /**
     * Fetch highly rated audiobooks (AvgRating catalog sort).
     */
    suspend fun fetchHighlyRated(
        limit: Int = 10,
        genre: String? = null,
    ): Result<List<LibraryItemEntity>> = runCatching {
        val results = audibleApi.fetchHighlyRated(limit = limit, genre = genre).getOrThrow()
        results.map { it.toLibraryItemEntity() }
    }

    suspend fun fetchPopularGenres(limit: Int = 20): Result<List<String>> = runCatching {
        audibleApi.fetchTrending(limit = limit).getOrThrow()
            .flatMap { it.genres.orEmpty() }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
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

    /**
     * Fetch Audible/Audnexus chapter names for a library item. Scraper-backed
     * items do not keep the original Audible ASIN, so fall back to a catalog
     * search by title and author.
     */
    suspend fun fetchChaptersForItem(
        item: LibraryItemEntity,
        region: String = "us",
    ): List<PlayerChapter> {
        val asin = item.sourceId
            .takeIf { item.source == ContentSource.AUDIBLE && AudibleApi.isValidASIN(it) }
            ?: audibleApi.search(item.title, item.author, region)
                .getOrNull()
                ?.firstOrNull()
                ?.asin
                ?.takeIf { AudibleApi.isValidASIN(it) }
            ?: return emptyList()

        return audibleApi.fetchChapters(asin, region)
            ?.chapters
            ?.mapIndexedNotNull { index, chapter ->
                val title = chapter.title.trim().ifBlank { "Chapter ${index + 1}" }
                val startMs = chapter.startOffsetMs.takeIf { it >= 0 }
                    ?: (chapter.startOffsetSec * 1000L)
                PlayerChapter(
                    title = title,
                    startMs = startMs,
                    endMs = chapter.lengthMs
                        .takeIf { it > 0 }
                        ?.let { startMs + it },
                )
            }
            .orEmpty()
    }

    // ── Mapping ───────────────────────────────────────────────────

    private fun com.forgeandfable.data.remote.model.AudibleSearchResult.toLibraryItemEntity() =
        LibraryItemEntity(
            title = title,
            author = author ?: "Unknown Author",
            description = description?.stripHtml() ?: "",
            genres = genres.orEmpty()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .joinToString(", "),
            seriesName = seriesName.orEmpty(),
            seriesNumber = seriesPosition?.toDoubleOrNull(),
            coverUrl = coverUrl,
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.AUDIBLE,
            sourceId = asin,
            durationMs = (durationMin ?: 0) * 60_000L,
            remoteUrl = null,
        )
}

private fun String.stripHtml(): String {
    return Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString().trim()
}
