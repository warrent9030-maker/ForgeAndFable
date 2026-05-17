package com.forgeandfable.data.remote

import com.forgeandfable.data.remote.model.TorBoxCacheResponse
import com.forgeandfable.data.remote.model.TorBoxDownloadRequest
import com.forgeandfable.data.remote.model.TorBoxDownloadResponse
import com.forgeandfable.data.remote.model.TorBoxSearchResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Retrofit service interface for api.torbox.app/v1
 *
 * Base URL: https://api.torbox.app/v1
 * Auth:     Bearer token injected by [TokenInterceptor]
 */
interface TorBoxApi {

    /** Search for books and audiobooks. */
    @GET("torrents/search")
    suspend fun search(
        @Query("query") query: String,
        @Query("type") type: String = "all",
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20,
    ): TorBoxSearchResponse

    /** Check whether a given hash is cached and available for direct download. */
    @GET("torrents/checkcached")
    suspend fun checkCached(
        @Query("hash") hash: String,
    ): TorBoxCacheResponse

    /** Submit a URL / magnet for download. */
    @POST("torrents/directdl")
    suspend fun directDownload(
        @Body request: TorBoxDownloadRequest,
    ): TorBoxDownloadResponse

    /** List current downloads (user's queue). */
    @GET("torrents/mylist")
    suspend fun myDownloads(
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20,
    ): TorBoxSearchResponse

    /** Delete a download by its ID. */
    @POST("torrents/delete")
    suspend fun deleteDownload(
        @Query("download_id") downloadId: String,
    ): TorBoxDownloadResponse
}
