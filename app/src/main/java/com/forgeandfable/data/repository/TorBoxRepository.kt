package com.forgeandfable.data.repository

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.model.TorBoxDownloadRequest
import com.forgeandfable.data.remote.model.TorBoxSearchResult
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType

/**
 * Thin wrapper around the TorBox Retrofit API.
 * Business logic (caching, retries, token refresh) lives here.
 */
class TorBoxRepository(
    private val torBoxApi: TorBoxApi,
) {

    /** Search for content on TorBox. */
    suspend fun search(query: String, type: String = "all"): Result<List<TorBoxSearchResult>> = runCatching {
        val response = torBoxApi.search(query, type)
        if (response.success && response.data != null) {
            response.data
        } else {
            throw Exception(response.error ?: "TorBox search failed")
        }
    }

    /** Check if a hash is cached. */
    suspend fun checkCached(hash: String): Result<Boolean> = runCatching {
        val response = torBoxApi.checkCached(hash)
        if (response.success) {
            response.data?.cached ?: false
        } else {
            throw Exception(response.error ?: "Cache check failed")
        }
    }

    /** Fetch the user's TorBox library and map to local entities. */
    suspend fun fetchMyLibrary(): Result<List<LibraryItemEntity>> = runCatching {
        val response = torBoxApi.myDownloads()
        if (!response.success || response.data == null) {
            throw Exception(response.error ?: "Failed to fetch TorBox library")
        }
        response.data.map { result ->
            LibraryItemEntity(
                title = result.title,
                author = result.author ?: "Unknown",
                description = result.description ?: "",
                coverUrl = result.coverUrl,
                mediaType = when (result.mediaType?.lowercase()) {
                    "audiobook" -> MediaType.AUDIOBOOK
                    else -> MediaType.EBOOK
                },
                format = when (result.format?.lowercase()) {
                    "epub" -> MediaFormat.EPUB
                    "pdf" -> MediaFormat.PDF
                    "mp3" -> MediaFormat.MP3
                    "m4b" -> MediaFormat.M4B
                    else -> MediaFormat.UNKNOWN
                },
                source = ContentSource.TORBOX,
                sourceId = result.id,
                fileSize = result.fileSize ?: 0L,
                durationMs = result.durationMs ?: 0L,
                pageCount = result.pageCount ?: 0,
            )
        }
    }

    /** Request a direct download URL. */
    suspend fun requestDownload(url: String): Result<String> = runCatching {
        val response = torBoxApi.directDownload(TorBoxDownloadRequest(url = url))
        if (response.success && response.data != null) {
            response.data.directDownloadUrl
                ?: throw Exception("No direct download URL returned")
        } else {
            throw Exception(response.error ?: "Download request failed")
        }
    }
}
