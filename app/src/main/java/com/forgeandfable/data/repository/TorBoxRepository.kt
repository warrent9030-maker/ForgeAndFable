package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.model.TorBoxDownloadRequest
import com.forgeandfable.data.remote.model.TorBoxSearchResult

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
