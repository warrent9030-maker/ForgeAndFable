package com.forgeandfable.data.remote

import com.forgeandfable.data.remote.model.RealDebridAddMagnetResponse
import com.forgeandfable.data.remote.model.RealDebridTorrent
import com.forgeandfable.data.remote.model.RealDebridUnrestrictResponse
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

interface RealDebridApi {
    @GET("user")
    suspend fun getUser(): Response<ResponseBody>

    @GET("user")
    suspend fun getUser(@Header("Authorization") authorization: String): Response<ResponseBody>

    @GET("torrents")
    suspend fun torrents(): Response<List<RealDebridTorrent>>

    @GET("torrents/info/{id}")
    suspend fun torrentInfo(@Path("id") id: String): Response<RealDebridTorrent>

    @GET("torrents/instantAvailability/{hash}")
    suspend fun instantAvailability(@Path("hash") hash: String): Response<ResponseBody>

    @FormUrlEncoded
    @POST("torrents/addMagnet")
    suspend fun addMagnet(@Field("magnet") magnet: String): Response<RealDebridAddMagnetResponse>

    @FormUrlEncoded
    @POST("torrents/selectFiles/{id}")
    suspend fun selectFiles(
        @Path("id") id: String,
        @Field("files") files: String,
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("unrestrict/link")
    suspend fun unrestrictLink(@Field("link") link: String): Response<RealDebridUnrestrictResponse>
}
