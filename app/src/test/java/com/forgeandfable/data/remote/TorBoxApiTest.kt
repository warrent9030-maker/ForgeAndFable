package com.forgeandfable.data.remote

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class TorBoxApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: TorBoxApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val json = Json { ignoreUnknownKeys = true }
        api = Retrofit.Builder()
            .baseUrl(server.url("/v1/api/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(TorBoxApi::class.java)
    }

    @Test
    fun createTorrentCanSendAsQueuedFalse() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":{"torrent_id":123}}"""),
        )

        runBlocking {
            api.createTorrent(
                magnet = "magnet:?xt=urn:btih:abc123&dn=Book".plainTextBody(),
                asQueued = "false".plainTextBody(),
                seed = "1".plainTextBody(),
            )
        }

        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("""name="as_queued""""))
        assertTrue(body.contains("false"))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun createTorrentSendsMagnetAsMultipartFormData() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":{"torrent_id":123}}"""),
        )

        val magnet = "magnet:?xt=urn:btih:abc123&dn=Book"
        val response = runBlocking {
            api.createTorrent(magnet.toRequestBody("text/plain".toMediaType()))
        }

        assertTrue(response.body()?.success == true)
        assertEquals(123, response.body()?.data?.torrentId)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/api/torrents/createtorrent", request.path)
        assertTrue(request.getHeader("Content-Type")?.startsWith("multipart/form-data") == true)

        val body = request.body.readUtf8()
        assertTrue(body.contains("""name="magnet""""))
        assertTrue(body.contains(magnet))
    }

    @Test
    fun requestDownloadUsesGetQueryParameters() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":"https://example.com/file.m4b"}"""),
        )

        val response = runBlocking {
            api.requestDownload(token = "token-123", torrentId = 456)
        }

        assertTrue(response.body()?.success == true)
        assertEquals("https://example.com/file.m4b", response.body()?.data?.url)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals(
            "/v1/api/torrents/requestdl?token=token-123&torrent_id=456&file_id=0&zip_link=false&redirect=false",
            request.path,
        )
    }

    @Test
    fun usenetAndWebDlMyListUseExpectedPaths() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":[]}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":[]}"""),
        )

        runBlocking {
            api.usenetDownloads(offset = 1, limit = 25, bypassCache = true)
            api.webDownloads(offset = 2, limit = 50, bypassCache = true)
        }

        assertEquals(
            "/v1/api/usenet/mylist?offset=1&limit=25&bypass_cache=true",
            server.takeRequest().path,
        )
        assertEquals(
            "/v1/api/webdl/mylist?offset=2&limit=50&bypass_cache=true",
            server.takeRequest().path,
        )
    }

    @Test
    fun queuedDownloadsUsesSourceTypeQuery() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":[]}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":[]}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":[]}"""),
        )

        runBlocking {
            api.queuedDownloads(type = "torrent", offset = 0, limit = 1000)
            api.queuedDownloads(type = "usenet", offset = 1, limit = 25)
            api.queuedDownloads(type = "webdl", offset = 2, limit = 50)
        }

        assertEquals(
            "/v1/api/queued/getqueued?type=torrent&offset=0&limit=1000",
            server.takeRequest().path,
        )
        assertEquals(
            "/v1/api/queued/getqueued?type=usenet&offset=1&limit=25",
            server.takeRequest().path,
        )
        assertEquals(
            "/v1/api/queued/getqueued?type=webdl&offset=2&limit=50",
            server.takeRequest().path,
        )
    }

    @Test
    fun sourceSpecificRequestDownloadUsesExpectedIdQuery() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":"https://example.com/usenet.m4b"}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":"https://example.com/web.epub"}"""),
        )

        runBlocking {
            api.requestUsenetDownload(token = "token-123", usenetId = 10, fileId = 5)
            api.requestWebDownload(token = "token-123", webId = 11, fileId = 6)
        }

        assertEquals(
            "/v1/api/usenet/requestdl?token=token-123&usenet_id=10&file_id=5&zip_link=false&redirect=false",
            server.takeRequest().path,
        )
        assertEquals(
            "/v1/api/webdl/requestdl?token=token-123&web_id=11&file_id=6&zip_link=false&redirect=false",
            server.takeRequest().path,
        )
    }

    @Test
    fun createUsenetDownloadSendsLinkAsMultipartFormData() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":{"usenet_id":321}}"""),
        )

        val response = runBlocking {
            api.createUsenetDownload(
                link = "https://example.com/book.nzb".plainTextBody(),
                name = "Book".plainTextBody(),
                asQueued = "false".plainTextBody(),
            )
        }

        assertTrue(response.body()?.success == true)
        assertEquals(321, response.body()?.data?.usenetId)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/api/usenet/createusenetdownload", request.path)
        assertTrue(request.getHeader("Content-Type")?.startsWith("multipart/form-data") == true)

        val body = request.body.readUtf8()
        assertTrue(body.contains("""name="link""""))
        assertTrue(body.contains("https://example.com/book.nzb"))
        assertTrue(body.contains("""name="name""""))
        assertTrue(body.contains("Book"))
        assertTrue(body.contains("""name="as_queued""""))
        assertTrue(body.contains("false"))
    }

    @Test
    fun createWebDownloadSendsLinkAsFormUrlEncoded() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":true,"data":{"web_id":654}}"""),
        )

        val response = runBlocking {
            api.createWebDownload(
                link = "https://example.com/book.m4b",
                name = "Book",
                asQueued = false,
            )
        }

        assertTrue(response.body()?.success == true)
        assertEquals(654, response.body()?.data?.webId)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/api/webdl/createwebdownload", request.path)
        assertEquals("application/x-www-form-urlencoded", request.getHeader("Content-Type")?.substringBefore(";"))
        assertEquals(
            "link=https%3A%2F%2Fexample.com%2Fbook.m4b&name=Book&as_queued=false",
            request.body.readUtf8(),
        )
    }
}

private fun String.plainTextBody(): RequestBody =
    toRequestBody("text/plain".toMediaType())
