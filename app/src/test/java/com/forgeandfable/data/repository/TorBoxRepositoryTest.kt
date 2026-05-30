package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.model.TorBoxCacheResponse
import com.forgeandfable.data.remote.model.TorBoxCreateTorrentData
import com.forgeandfable.data.remote.model.TorBoxCreateTorrentResponse
import com.forgeandfable.data.remote.model.TorBoxDownloadData
import com.forgeandfable.data.remote.model.TorBoxDownloadResponse
import com.forgeandfable.data.remote.model.TorBoxFile
import com.forgeandfable.data.remote.model.TorBoxMyListResponse
import com.forgeandfable.data.remote.model.TorBoxQueuedResponse
import com.forgeandfable.data.remote.model.TorBoxQueuedTorrent
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.domain.model.MediaFormat
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Response

class TorBoxRepositoryTest {

    @Test
    fun checkAuthWithApiKeyUsesOneOffAuthorizationHeaderAndSucceeds() {
        val api = FakeTorBoxApi(
            getUserWithAuthResponse = Response.success("{}".jsonResponseBody()),
        )
        val repository = TorBoxRepository(api)

        val result = runBlocking { repository.checkAuth("  typed-token  ") }

        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull() == true)
        assertEquals("Bearer typed-token", api.lastAuthorizationHeader)
    }

    @Test
    fun checkAuthWithApiKeyTreatsUnsuccessfulResponseAsFailure() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(
                getUserWithAuthResponse = Response.error(
                    401,
                    """{"detail":"invalid token"}""".jsonResponseBody(),
                ),
            ),
        )

        val result = runBlocking { repository.checkAuth("bad-token") }

        assertTrue(result.isFailure)
        assertFalse(result.getOrDefault(false))
    }

    @Test
    fun checkAuthWithApiKeyPropagatesNetworkErrorAsFailure() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(getUserWithAuthError = java.io.IOException("network down")),
        )

        val result = runBlocking { repository.checkAuth("typed-token") }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("network down"))
    }

    @Test
    fun checkAuthWithBlankApiKeyFailsWithoutCallingApi() {
        val api = FakeTorBoxApi()
        val repository = TorBoxRepository(api)

        val result = runBlocking { repository.checkAuth("   ") }

        assertTrue(result.isFailure)
        assertNull(api.lastAuthorizationHeader)
    }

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

    @Test
    fun resolveDownloadUrlPrefersFreshRequestWhenIdsExist() {
        val api = FakeTorBoxApi(
            requestDownloadResponse = Response.success(
                TorBoxDownloadResponse(
                    success = true,
                    data = TorBoxDownloadData(url = "https://fresh.torbox/download.epub"),
                ),
            ),
        )
        val repository = TorBoxRepository(api)

        val result = runBlocking {
            repository.resolveDownloadUrl(
                token = "token",
                torrentId = 42,
                fileId = 10,
                remoteUrl = "https://stale.torbox/download.epub",
            )
        }

        assertTrue(result.isSuccess)
        assertEquals("https://fresh.torbox/download.epub", result.getOrNull()?.url)
        assertNull(result.getOrNull()?.requestError)
        assertEquals(42, api.lastRequestDownloadTorrentId)
        assertEquals(10, api.lastRequestDownloadFileId)
    }

    @Test
    fun resolveDownloadUrlFallsBackToRemoteUrlWhenRequestFails() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(
                requestDownloadResponse = Response.error(
                    400,
                    """{"detail":"expired"}""".jsonResponseBody(),
                ),
            ),
        )

        val result = runBlocking {
            repository.resolveDownloadUrl(
                token = "token",
                torrentId = 42,
                fileId = null,
                remoteUrl = "https://stale.torbox/download.epub",
            )
        }

        assertTrue(result.isSuccess)
        assertEquals("https://stale.torbox/download.epub", result.getOrNull()?.url)
        assertTrue(result.getOrNull()?.requestError.orEmpty().contains("expired"))
    }

    @Test
    fun resolveDownloadUrlUsesRemoteUrlWhenNoTorrentIdExists() {
        val api = FakeTorBoxApi()
        val repository = TorBoxRepository(api)

        val result = runBlocking {
            repository.resolveDownloadUrl(
                token = "token",
                torrentId = null,
                fileId = 10,
                remoteUrl = "https://remote.example/download.epub",
            )
        }

        assertTrue(result.isSuccess)
        assertEquals("https://remote.example/download.epub", result.getOrNull()?.url)
        assertNull(api.lastRequestDownloadTorrentId)
    }

    @Test
    fun resolveDownloadUrlFailsClearlyWhenNoTorrentIdOrRemoteUrlExists() {
        val repository = TorBoxRepository(FakeTorBoxApi())

        val result = runBlocking {
            repository.resolveDownloadUrl(
                token = "token",
                torrentId = null,
                fileId = null,
                remoteUrl = "   ",
            )
        }

        assertTrue(result.isFailure)
        assertTrue(
            result.exceptionOrNull()?.message.orEmpty()
                .contains("TorBox did not provide a torrent ID or download URL."),
        )
    }

    @Test
    fun submitTorrentSucceedsWithoutReturnedTorrentIdWhenHashIsKnown() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(
                createTorrentResponse = Response.success(
                    TorBoxCreateTorrentResponse(
                        success = true,
                        data = TorBoxCreateTorrentData(hash = "abcdef"),
                    ),
                ),
            ),
        )

        val result = runBlocking {
            repository.submitTorrent("magnet:?xt=urn:btih:abcdef&dn=Book")
        }

        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()?.torrentId == null)
        assertTrue(result.getOrNull()?.hash == "abcdef")
    }

    @Test
    fun submitTorrentDoesNotTreatQueuedErrorAsAccepted() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(
                createTorrentResponse = Response.error(
                    400,
                    """{"detail":"Torrent is already queued"}""".jsonResponseBody(),
                ),
            ),
        )

        val result = runBlocking {
            repository.submitTorrent("magnet:?xt=urn:btih:abcdef&dn=Book")
        }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Torrent is already queued"))
    }

    @Test
    fun fetchTorrentCanMatchByHashWhenIdIsUnknown() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(
                myDownloadsResponse = TorBoxMyListResponse(
                    success = true,
                    data = listOf(
                        TorBoxTorrent(id = 42, name = "The Martian", hash = "abc123"),
                    ),
                ),
            ),
        )

        val result = runBlocking { repository.fetchTorrent(torrentId = null, hash = "ABC123") }

        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()?.id == 42)
    }

    @Test
    fun isQueuedMatchesQueuedTorrentByHash() {
        val repository = TorBoxRepository(
            FakeTorBoxApi(
                queuedResponse = TorBoxQueuedResponse(
                    success = true,
                    data = listOf(TorBoxQueuedTorrent(id = 7, name = "Project Hail Mary", hash = "abc123")),
                ),
            ),
        )

        val result = runBlocking { repository.isQueued(torrentId = null, hash = "ABC123") }

        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull() == true)
    }

    @Test
    fun listDownloadableFilesKeepsOnlyBookAndAudioFiles() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val torrent = TorBoxTorrent(
            id = 1,
            name = "Mixed Pack",
            downloadPresent = true,
            files = listOf(
                TorBoxFile(id = 10, name = "Book.m4b", size = 100),
                TorBoxFile(id = 11, name = "Book.epub", size = 200),
                TorBoxFile(id = 12, name = "Trailer.mp4", size = 300),
                TorBoxFile(id = 13, name = "Archive.zip", size = 400),
            ),
        )

        val files = repository.listDownloadableFiles(torrent)

        assertTrue(files.map { it.id }.containsAll(listOf(10, 11)))
        assertTrue(files.none { it.id == 12 || it.id == 13 })
        assertTrue(files.any { it.format == MediaFormat.M4B })
        assertTrue(files.any { it.format == MediaFormat.EPUB })
    }

    @Test
    fun filterBrowseableBookTorrentsKeepsOnlyBookAndAudiobookTorrents() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val torrents = listOf(
            TorBoxTorrent(
                id = 1,
                name = "Book Pack",
                files = listOf(
                    TorBoxFile(id = 10, name = "Book.epub"),
                    TorBoxFile(id = 11, name = "Trailer.mp4"),
                ),
            ),
            TorBoxTorrent(
                id = 2,
                name = "Audiobook",
                files = listOf(TorBoxFile(id = 12, name = "Audiobook.m4b")),
            ),
            TorBoxTorrent(
                id = 3,
                name = "Movie Pack",
                files = listOf(TorBoxFile(id = 13, name = "Movie.1080p.mkv")),
            ),
            TorBoxTorrent(
                id = 4,
                name = "Show.S02E04.720p.WEB-DL",
                files = listOf(TorBoxFile(id = 14, name = "Show.S02E04.mp4")),
            ),
            TorBoxTorrent(
                id = 5,
                name = "Archive",
                files = listOf(TorBoxFile(id = 15, name = "Archive.zip")),
            ),
        )

        val result = repository.filterBrowseableBookTorrents(torrents)

        assertTrue(result.map { it.id } == listOf(1, 2))
    }

    @Test
    fun filterBrowseableBookTorrentsClassifiesFilelessNamesConservatively() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val torrents = listOf(
            TorBoxTorrent(id = 1, name = "Project Hail Mary by Andy Weir"),
            TorBoxTorrent(id = 2, name = "Novel.epub"),
            TorBoxTorrent(id = 3, name = "Movie.2024.1080p.BluRay.x265"),
            TorBoxTorrent(id = 4, name = "Series S01E03 HDTV"),
            TorBoxTorrent(id = 5, name = "Feature Film.mp4"),
        )

        val result = repository.filterBrowseableBookTorrents(torrents)

        assertTrue(result.map { it.id } == listOf(1, 2))
    }

    @Test
    fun fetchRemoteInboxItemsIncludesTorrentUsenetAndWebDlItems() {
        val api = FakeTorBoxApi(
            myDownloadsResponse = TorBoxMyListResponse(
                success = true,
                data = listOf(TorBoxTorrent(id = 1, name = "Torrent Book.epub")),
            ),
            usenetDownloadsResponse = TorBoxMyListResponse(
                success = true,
                data = listOf(TorBoxTorrent(id = 2, name = "Usenet Audiobook.m4b")),
            ),
            webDownloadsResponse = TorBoxMyListResponse(
                success = true,
                data = listOf(TorBoxTorrent(id = 3, name = "WebDL Novel.pdf")),
            ),
        )
        val repository = TorBoxRepository(api)

        val result = runBlocking { repository.fetchRemoteInboxItems(bypassCache = true) }

        assertTrue(result.isSuccess)
        assertEquals(
            listOf(TorBoxSourceType.TORRENT, TorBoxSourceType.USENET, TorBoxSourceType.WEBDL),
            result.getOrThrow().map { it.sourceType },
        )
        assertEquals(true, api.lastTorrentBypassCache)
        assertEquals(true, api.lastUsenetBypassCache)
        assertEquals(true, api.lastWebDlBypassCache)
    }

    @Test
    fun fetchAllRemoteQueueItemsIncludesTorrentUsenetAndWebDlItems() {
        val api = FakeTorBoxApi(
            queuedResponses = mapOf(
                "torrent" to TorBoxQueuedResponse(
                    success = true,
                    data = listOf(TorBoxQueuedTorrent(id = 1, name = "Torrent Book")),
                ),
                "usenet" to TorBoxQueuedResponse(
                    success = true,
                    data = listOf(TorBoxQueuedTorrent(id = 2, name = "Usenet Book")),
                ),
                "webdl" to TorBoxQueuedResponse(
                    success = true,
                    data = listOf(TorBoxQueuedTorrent(id = 3, name = "WebDL Book")),
                ),
            ),
        )
        val repository = TorBoxRepository(api)

        val result = runBlocking { repository.fetchAllQueuedDownloads() }

        assertTrue(result.isSuccess)
        assertEquals(
            listOf(TorBoxSourceType.TORRENT, TorBoxSourceType.USENET, TorBoxSourceType.WEBDL),
            result.getOrThrow().map { it.sourceType },
        )
        assertEquals(listOf("torrent", "usenet", "webdl"), api.queuedTypes)
    }

    @Test
    fun fetchRemoteQueueItemsCanFetchSingleSourceType() {
        val api = FakeTorBoxApi(
            queuedResponses = mapOf(
                "usenet" to TorBoxQueuedResponse(
                    success = true,
                    data = listOf(TorBoxQueuedTorrent(id = 2, name = "Usenet Book")),
                ),
            ),
        )
        val repository = TorBoxRepository(api)

        val result = runBlocking { repository.fetchQueuedDownloads(TorBoxSourceType.USENET) }

        assertTrue(result.isSuccess)
        assertEquals(listOf(TorBoxSourceType.USENET), result.getOrThrow().map { it.sourceType })
        assertEquals(listOf("usenet"), api.queuedTypes)
    }

    @Test
    fun filterBrowseableBookRemoteItemsKeepsUsenetAndWebDlBooks() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val remoteItems = listOf(
            TorBoxRemoteItem(
                sourceType = TorBoxSourceType.USENET,
                item = TorBoxTorrent(
                    id = 10,
                    name = "Usenet Pack",
                    files = listOf(TorBoxFile(id = 100, name = "Project Hail Mary.m4b")),
                ),
            ),
            TorBoxRemoteItem(
                sourceType = TorBoxSourceType.WEBDL,
                item = TorBoxTorrent(
                    id = 11,
                    name = "Web Pack",
                    files = listOf(TorBoxFile(id = 101, name = "The Martian.epub")),
                ),
            ),
            TorBoxRemoteItem(
                sourceType = TorBoxSourceType.WEBDL,
                item = TorBoxTorrent(
                    id = 12,
                    name = "Movie Pack",
                    files = listOf(TorBoxFile(id = 102, name = "Movie.1080p.mkv")),
                ),
            ),
        )

        val result = repository.filterBrowseableBookRemoteItems(remoteItems)

        assertEquals(
            listOf(TorBoxSourceType.USENET, TorBoxSourceType.WEBDL),
            result.map { it.sourceType },
        )
        assertEquals(listOf(10, 11), result.map { it.item.id })
    }

    @Test
    fun filterBrowseableBookRemoteItemsExcludesObviousVideoAcrossSources() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val remoteItems = listOf(
            TorBoxRemoteItem(TorBoxSourceType.TORRENT, TorBoxTorrent(id = 1, name = "Movie.2160p.BluRay.x265")),
            TorBoxRemoteItem(TorBoxSourceType.USENET, TorBoxTorrent(id = 2, name = "Series S01E04 WEB-DL")),
            TorBoxRemoteItem(TorBoxSourceType.WEBDL, TorBoxTorrent(id = 3, name = "Feature Film.mp4")),
            TorBoxRemoteItem(TorBoxSourceType.USENET, TorBoxTorrent(id = 4, name = "Novel by Author")),
        )

        val result = repository.filterBrowseableBookRemoteItems(remoteItems)

        assertEquals(listOf(4), result.map { it.item.id })
    }

    @Test
    fun mapRemoteItemToItemsNamespacesSourceIds() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val usenetItem = TorBoxRemoteItem(
            sourceType = TorBoxSourceType.USENET,
            item = TorBoxTorrent(
                id = 42,
                name = "Usenet Book",
                files = listOf(TorBoxFile(id = 10, name = "Usenet Book.epub")),
            ),
        )
        val webDlItem = TorBoxRemoteItem(
            sourceType = TorBoxSourceType.WEBDL,
            item = TorBoxTorrent(id = 99, name = "Web Novel by Author"),
        )

        val usenetLibraryItem = repository.mapRemoteItemToItems(usenetItem).single()
        val webDlLibraryItem = repository.mapRemoteItemToItems(webDlItem).single()

        assertEquals("torbox:usenet:42:10", usenetLibraryItem.sourceId)
        assertEquals("torbox:webdl:99", webDlLibraryItem.sourceId)
    }

    @Test
    fun mapTorrentToItemsKeepsTorBoxIdsForDownloadResume() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val torrent = TorBoxTorrent(
            id = 42,
            name = "The Martian",
            files = listOf(TorBoxFile(id = 10, name = "The Martian.m4b", size = 100)),
        )

        val item = repository.mapTorrentToItems(torrent).single()

        assertTrue(item.torBoxTorrentId == 42)
        assertTrue(item.torBoxFileId == 10)
    }

    @Test
    fun mapTorrentToItemsKeepsExistingTorrentSourceIdCompatibility() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val torrent = TorBoxTorrent(
            id = 42,
            name = "The Martian",
            files = listOf(TorBoxFile(id = 10, name = "The Martian.m4b", size = 100)),
        )

        val item = repository.mapTorrentToItems(torrent).single()

        assertEquals("42_10", item.sourceId)
    }

    @Test
    fun readinessIsReadyWhenDownloadIsPresentWithValidFiles() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val torrent = TorBoxTorrent(
            id = 1,
            name = "Ready Pack",
            downloadPresent = true,
            files = listOf(TorBoxFile(id = 10, name = "Book.m4b")),
        )

        val readiness = repository.readiness(torrent)

        assertTrue(readiness is TorBoxReadiness.Ready)
    }

    @Test
    fun readinessFailsForFailedStatus() {
        val repository = TorBoxRepository(FakeTorBoxApi())
        val torrent = TorBoxTorrent(
            id = 1,
            name = "Dead Pack",
            status = "failed",
            files = emptyList(),
        )

        val readiness = repository.readiness(torrent)

        assertTrue(readiness is TorBoxReadiness.Failed)
    }

    private fun String.jsonResponseBody(): ResponseBody =
        toResponseBody("application/json".toMediaType())

    private class FakeTorBoxApi(
        private val createTorrentResponse: Response<TorBoxCreateTorrentResponse> =
            Response.success(TorBoxCreateTorrentResponse(success = true)),
        private val requestDownloadResponse: Response<TorBoxDownloadResponse> =
            Response.success(TorBoxDownloadResponse(success = true)),
        private val getUserWithAuthResponse: Response<ResponseBody> =
            Response.success("{}".toResponseBody("application/json".toMediaType())),
        private val getUserWithAuthError: Throwable? = null,
        private val myDownloadsResponse: TorBoxMyListResponse =
            TorBoxMyListResponse(success = true, data = emptyList()),
        private val usenetDownloadsResponse: TorBoxMyListResponse =
            TorBoxMyListResponse(success = true, data = emptyList()),
        private val webDownloadsResponse: TorBoxMyListResponse =
            TorBoxMyListResponse(success = true, data = emptyList()),
        private val queuedResponse: TorBoxQueuedResponse =
            TorBoxQueuedResponse(success = true, data = emptyList()),
        private val queuedResponses: Map<String, TorBoxQueuedResponse> = emptyMap(),
    ) : TorBoxApi {
        var lastAuthorizationHeader: String? = null
            private set
        var lastRequestDownloadTorrentId: Int? = null
            private set
        var lastRequestDownloadFileId: Int? = null
            private set
        var lastTorrentBypassCache: Boolean? = null
            private set
        var lastUsenetBypassCache: Boolean? = null
            private set
        var lastWebDlBypassCache: Boolean? = null
            private set
        val queuedTypes = mutableListOf<String>()

        override suspend fun myDownloads(
            offset: Int,
            limit: Int,
            bypassCache: Boolean,
        ): TorBoxMyListResponse {
            lastTorrentBypassCache = bypassCache
            return myDownloadsResponse
        }

        override suspend fun usenetDownloads(
            offset: Int,
            limit: Int,
            bypassCache: Boolean,
        ): TorBoxMyListResponse {
            lastUsenetBypassCache = bypassCache
            return usenetDownloadsResponse
        }

        override suspend fun webDownloads(
            offset: Int,
            limit: Int,
            bypassCache: Boolean,
        ): TorBoxMyListResponse {
            lastWebDlBypassCache = bypassCache
            return webDownloadsResponse
        }

        override suspend fun queuedDownloads(
            type: String,
            offset: Int,
            limit: Int,
        ): TorBoxQueuedResponse {
            queuedTypes += type
            return queuedResponses[type] ?: queuedResponse
        }

        override suspend fun checkCached(hash: String): TorBoxCacheResponse = error("Not used")

        override suspend fun requestDownload(
            token: String,
            torrentId: Int,
            fileId: Int,
            zipLink: Boolean,
            redirect: Boolean,
        ): Response<TorBoxDownloadResponse> {
            lastRequestDownloadTorrentId = torrentId
            lastRequestDownloadFileId = fileId
            return requestDownloadResponse
        }

        override suspend fun requestUsenetDownload(
            token: String,
            usenetId: Int,
            fileId: Int,
            zipLink: Boolean,
            redirect: Boolean,
        ): Response<TorBoxDownloadResponse> {
            lastRequestDownloadTorrentId = usenetId
            lastRequestDownloadFileId = fileId
            return requestDownloadResponse
        }

        override suspend fun requestWebDownload(
            token: String,
            webId: Int,
            fileId: Int,
            zipLink: Boolean,
            redirect: Boolean,
        ): Response<TorBoxDownloadResponse> {
            lastRequestDownloadTorrentId = webId
            lastRequestDownloadFileId = fileId
            return requestDownloadResponse
        }

        override suspend fun createTorrent(
            magnet: RequestBody,
            asQueued: RequestBody?,
            seed: RequestBody?,
        ): Response<TorBoxCreateTorrentResponse> =
            createTorrentResponse

        override suspend fun getUser(): Response<ResponseBody> = error("Not used")

        override suspend fun getUser(authorization: String): Response<ResponseBody> {
            lastAuthorizationHeader = authorization
            getUserWithAuthError?.let { throw it }
            return getUserWithAuthResponse
        }
    }
}
