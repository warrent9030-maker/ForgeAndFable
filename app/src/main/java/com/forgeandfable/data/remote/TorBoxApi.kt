package com.forgeandfable.data.remote

import com.forgeandfable.data.remote.model.TorBoxCacheResponse
import com.forgeandfable.data.remote.model.TorBoxCreateTorrentResponse
import com.forgeandfable.data.remote.model.TorBoxDownloadResponse
import com.forgeandfable.data.remote.model.TorBoxMyListResponse
import com.forgeandfable.data.remote.model.TorBoxQueuedResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.Part
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Retrofit service interface for api.torbox.app/v1/api
 *
 * Base URL: https://api.torbox.app/v1/api
 * Auth:     Bearer token injected by [TokenInterceptor]
 *
 * Endpoints sourced from the TorBox OpenAPI spec:
 *   https://api.torbox.app/openapi.json
 */
interface TorBoxApi {

    /** List the user's torrents. */
    @GET("torrents/mylist")
    suspend fun myDownloads(
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 1000,
        @Query("bypass_cache") bypassCache: Boolean = false,
    ): TorBoxMyListResponse

    @GET("queued/getqueued")
    suspend fun queuedDownloads(
        @Query("type") type: String = "torrent",
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 1000,
    ): TorBoxQueuedResponse

    /** Check whether a hash is cached. */
    @GET("torrents/checkcached")
    suspend fun checkCached(
        @Query("hash") hash: String,
    ): TorBoxCacheResponse

    /** Request a download URL for a torrent file. */
    @GET("torrents/requestdl")
    suspend fun requestDownload(
        @Query("token") token: String,
        @Query("torrent_id") torrentId: Int,
        @Query("file_id") fileId: Int = 0,
        @Query("zip_link") zipLink: Boolean = false,
        @Query("redirect") redirect: Boolean = false,
    ): Response<TorBoxDownloadResponse>

    /** Submit a magnet link to create a torrent. */
    @Multipart
    @POST("torrents/createtorrent")
    suspend fun createTorrent(
        @Part("magnet") magnet: RequestBody,
        @Part("as_queued") asQueued: RequestBody? = null,
        @Part("seed") seed: RequestBody? = null,
    ): Response<TorBoxCreateTorrentResponse>

    /** Get the current user's info (lightweight auth check). */
    @GET("user/me")
    suspend fun getUser(): retrofit2.Response<ResponseBody>

    /** Get the current user's info using a one-off auth header. */
    @GET("user/me")
    suspend fun getUser(
        @Header("Authorization") authorization: String,
    ): retrofit2.Response<ResponseBody>
}
