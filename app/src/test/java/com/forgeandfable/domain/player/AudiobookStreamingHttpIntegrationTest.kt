package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Controlled HTTP evidence for the resolver/coordinator and refresh seams. */
class AudiobookStreamingHttpIntegrationTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()

    @After
    fun tearDown() {
        client.dispatcher.executorService.shutdown()
        server.shutdown()
    }

    @Test
    fun `single file resolver URL is consumed by controlled HTTP and coordinator starts without storage`() = runTest {
        server.enqueue(audioResponse("single-file-audio"))
        server.start()
        val source = item(id = 10, url = server.url("/book.m4b").toString())
        val resolver = DefaultAudiobookStreamResolver(tokens(), noOpTorBox(), noOpRealDebrid())
        val playerCalls = mutableListOf<PlaybackCall>()
        val coordinator = coordinator(resolver, source, playerCalls)

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playExact(source))
        val call = playerCalls.single()
        assertEquals(listOf(source.remoteUrl), call.urls)
        assertEquals("single-file-audio", get(call.urls.single()))
        assertEquals(listOf(0L), call.partDurationsMs)
        assertTrue(call.urls.none { it.startsWith("file:") })
    }

    @Test
    fun `multipart resolver HTTP responses preserve provider order IDs durations and book resume mapping`() = runTest {
        server.start()
        val firstUrl = server.url("/part-1.m4b").toString()
        val secondUrl = server.url("/part-2.m4b").toString()
        server.enqueue(audioResponse("part-one"))
        server.enqueue(audioResponse("part-two"))
        val parts = DebridAudioParts.encode(
            listOf(
                DebridAudioPart(2, "second", provider = DebridAudioProvider.REAL_DEBRID),
                DebridAudioPart(1, "first", provider = DebridAudioProvider.REAL_DEBRID),
            ),
        )
        val gateway = object : RealDebridAudioGateway {
            override suspend fun resolveSingle(torrentId: String, fileId: Int) =
                RealDebridAudioResolution(fileId, if (fileId == 1) firstUrl else secondUrl)
            override suspend fun resolveMultipart(torrentId: String, fileIds: List<Int>) =
                fileIds.map { id -> RealDebridAudioResolution(id, if (id == 1) firstUrl else secondUrl) }
        }
        val source = item(id = 20, url = "", source = ContentSource.REAL_DEBRID, parts = DebridAudioParts.decode(parts))
            .copy(realDebridTorrentId = "torrent-20", localPartDurationsMs = "[10000,20000]")
        val resolver = DefaultAudiobookStreamResolver(tokens(), noOpTorBox(), gateway)
        val calls = mutableListOf<PlaybackCall>()
        val coordinator = coordinator(resolver, source, calls, ProgressEntity(libraryItemId = source.id, positionMs = 15_000L))

        assertEquals(AudiobookPlaybackResult.Started, coordinator.playExact(source))
        val call = calls.single()
        assertEquals(listOf(firstUrl, secondUrl), call.urls)
        assertEquals(listOf("1", "2"), call.refreshDescriptor!!.fileIds)
        assertEquals(listOf(10_000L, 20_000L), call.partDurationsMs)
        val selection = AutoPlaybackResolver.resolve(call.urls, call.partDurationsMs, call.seekToMs)!!
        assertEquals(1, selection.startIndex)
        assertEquals(5_000L, selection.startPositionMs)
        assertEquals("part-one", get(call.urls[0]))
        assertEquals("part-two", get(call.urls[1]))
    }

    @Test
    fun `expired URL refreshes once and preserves book position, then refuses a second refresh`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(audioResponse("refreshed-audio"))
        server.start()
        var resolutions = 0
        val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, "torrent-30", listOf("7"), partDurationsMs = listOf(60_000L))
        val gateway = object : RealDebridAudioGateway {
            override suspend fun resolveSingle(torrentId: String, fileId: Int): RealDebridAudioResolution {
                resolutions++
                return RealDebridAudioResolution(fileId, server.url(if (resolutions == 1) "/expired.m4b" else "/fresh.m4b").toString())
            }
            override suspend fun resolveMultipart(torrentId: String, fileIds: List<Int>) = error("not used")
        }
        val resolver = DefaultAudiobookStreamResolver(tokens(), noOpTorBox(), gateway)
        val initial = resolver.resolve(item(30, "https://example.test/initial.m4b").copy(source = ContentSource.REAL_DEBRID, realDebridTorrentId = "torrent-30", realDebridFileId = 7)) as AudiobookStreamResult.Playable
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(initial.refreshDescriptor ?: descriptor)
        val attempt = controller.claimRefresh(42_500L)!!
        assertEquals(401, getCode(initial.urls.single()))
        val refreshed = RemotePlaybackRestoreResolver.resolve(attempt.descriptor, resolver::refresh)!!
        assertEquals("refreshed-audio", get(refreshed.urls.single()))
        assertEquals(2, resolutions)
        assertEquals(42_500L, attempt.positionMs)
        assertTrue(controller.acceptRefreshReload(attempt, refreshed.refreshDescriptor))
        assertEquals(null, controller.claimRefresh(42_500L))
    }

    @Test
    fun `refreshed endpoint failure consumes the one shot gate without a loop`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        server.start()
        var refreshResolutions = 0
        val descriptor = StreamRefreshDescriptor(
            StreamRefreshDescriptor.SourceType.REAL_DEBRID,
            "torrent-40",
            listOf("8"),
        )
        val gateway = object : RealDebridAudioGateway {
            override suspend fun resolveSingle(torrentId: String, fileId: Int): RealDebridAudioResolution {
                refreshResolutions++
                return RealDebridAudioResolution(fileId, server.url("/still-expired.m4b").toString())
            }
            override suspend fun resolveMultipart(torrentId: String, fileIds: List<Int>) = error("not used")
        }
        val resolver = DefaultAudiobookStreamResolver(tokens(), noOpTorBox(), gateway)
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(descriptor)
        val attempt = controller.claimRefresh(9_000L)!!

        val refreshed = RemotePlaybackRestoreResolver.resolve(attempt.descriptor, resolver::refresh)!!
        assertEquals(403, getCode(refreshed.urls.single()))
        assertEquals(1, refreshResolutions)
        assertEquals(null, controller.claimRefresh(attempt.positionMs))
    }

    private fun coordinator(resolver: AudiobookStreamResolver, source: LibraryItemEntity, calls: MutableList<PlaybackCall>, progress: ProgressEntity? = null) =
        AudiobookPlaybackCoordinator(resolver, { UserSettingsEntity() }, { progress }, { calls += it }, { false })

    private fun get(url: String): String = client.newCall(Request.Builder().url(url).build()).execute().use { it.body!!.string() }
    private fun getCode(url: String): Int = client.newCall(Request.Builder().url(url).build()).execute().use { it.code }
    private fun audioResponse(body: String) = MockResponse().setResponseCode(200).setHeader("Content-Type", "audio/mp4").setBody(body)
    private fun tokens() = object : TokenProvider {
        override suspend fun getToken(): String = "token"
        override suspend fun saveToken(token: String) = Unit
        override suspend fun clearToken() = Unit
        override suspend fun getToken(provider: DebridProviderKey): String = "token"
        override suspend fun saveToken(provider: DebridProviderKey, token: String) = Unit
        override suspend fun clearToken(provider: DebridProviderKey) = Unit
    }
    private fun noOpTorBox() = TorBoxAudioGateway { _, _, _, _ -> error("not used") }
    private fun noOpRealDebrid() = object : RealDebridAudioGateway {
        override suspend fun resolveSingle(torrentId: String, fileId: Int) = error("not used")
        override suspend fun resolveMultipart(torrentId: String, fileIds: List<Int>) = error("not used")
    }
    private fun item(id: Long, url: String, source: ContentSource = ContentSource.CUSTOM_SCRAPER, parts: List<DebridAudioPart> = emptyList()) = LibraryItemEntity(
        id = id, title = "Book", author = "Author", mediaType = MediaType.AUDIOBOOK, source = source, sourceId = "source-$id", remoteUrl = url,
        downloadStatus = DownloadStatus.NONE, torBoxAudioParts = parts.takeIf { it.isNotEmpty() }?.let(DebridAudioParts::encode), format = com.forgeandfable.domain.model.MediaFormat.M4B,
    )
}
