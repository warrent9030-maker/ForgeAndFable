package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.model.TorBoxCacheResponse
import com.forgeandfable.data.remote.model.TorBoxCreateTorrentResponse
import com.forgeandfable.data.remote.model.TorBoxDownloadResponse
import com.forgeandfable.data.remote.model.TorBoxMyListResponse
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class TorBoxRepositoryTest {

    @Test
    fun createTorrentFailureIncludesTorBoxErrorBody() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(
                createTorrentResponse = Response.error(
                    400,
                    """{"detail":"invalid magnet"}""".jsonResponseBody(),
                ),
            ),
        )

        val result = runBlocking { repository.createTorrent("magnet:?bad") }

        assertTrue(result.isFailure)
        assertTrue(
            result.exceptionOrNull()?.message.orEmpty()
                .contains("Create torrent failed (HTTP 400). TorBox says: invalid magnet"),
        )
    }

    @Test
    fun requestDownloadFailureIncludesTorBoxErrorBody() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(
                requestDownloadResponse = Response.error(
                    400,
                    """{"error":"torrent_id is required"}""".jsonResponseBody(),
                ),
            ),
        )

        val result = runBlocking { repository.requestDownloadUrl("token", torrentId = 0) }

        assertTrue(result.isFailure)
        assertTrue(
            result.exceptionOrNull()?.message.orEmpty()
                .contains("Request download URL failed (HTTP 400). TorBox says: torrent_id is required"),
        )
    }

    private fun String.jsonResponseBody(): ResponseBody =
        toResponseBody("application/json".toMediaType())

    private class FakeTorBoxApi(
        private val createTorrentResponse: Response<TorBoxCreateTorrentResponse> =
            Response.success(TorBoxCreateTorrentResponse(success = true)),
        private val requestDownloadResponse: Response<TorBoxDownloadResponse> =
            Response.success(TorBoxDownloadResponse(success = true)),
    ) : TorBoxApi {
        override suspend fun myDownloads(
            offset: Int,
            limit: Int,
            bypassCache: Boolean,
        ): TorBoxMyListResponse = error("Not used")

        override suspend fun checkCached(hash: String): TorBoxCacheResponse = error("Not used")

        override suspend fun requestDownload(
            token: String,
            torrentId: Int,
            fileId: Int,
            zipLink: Boolean,
            redirect: Boolean,
        ): Response<TorBoxDownloadResponse> = requestDownloadResponse

        override suspend fun createTorrent(magnet: RequestBody): Response<TorBoxCreateTorrentResponse> =
            createTorrentResponse

        override suspend fun getUser(): Response<ResponseBody> = error("Not used")
    }
}
