package com.forgeandfable.domain.player

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.flow.flowOf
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
        client.connectionPool.evictAll()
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
        val response = client.newCall(Request.Builder().url(call.urls.single()).build()).execute().use { it.body!!.string() }
        assertEquals("single-file-audio", response)
        val request = server.takeRequest()
        assertEquals("/book.m4b", request.path)
        assertEquals(listOf(0L), call.partDurationsMs)
        assertTrue(call.urls.none { it.startsWith("file:") })
    }

    @Test
    fun `multipart production loader consumes ordered URLs and maps book resume position`() = runTest {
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
        val session = StreamRefreshSessionController()
        session.beginExplicitLoad(call.refreshDescriptor)
        val loadedPlaylist = mutableListOf<String>()
        var seekPosition = -1L
        val port = object : PlayerErrorRecoveryPort {
            override fun currentBookPositionMs() = call.seekToMs
            override suspend fun resolve(descriptor: StreamRefreshDescriptor) = resolver.refresh(descriptor)
            override suspend fun load(request: PlayerRecoveryLoadRequest) {
                seekPosition = request.positionMs
                loadedPlaylist += request.playable.urls.map { url ->
                    client.newCall(Request.Builder().url(url).build()).execute().use { response -> response.body!!.string() }
                }
            }
        }
        val recovery = ForgePlayerManager.createPlayerErrorRecoveryControllerForTest(port)
        recovery.beginExplicitLoad(call.refreshDescriptor)
        assertEquals(PlaybackRecoveryOutcome.RECOVERED, recovery.recover(httpError(401), playWhenReady = true))
        assertEquals(listOf("part-one", "part-two"), loadedPlaylist)
        assertEquals(listOf("/part-1.m4b", "/part-2.m4b"), listOf(server.takeRequest().path, server.takeRequest().path))
        assertEquals(call.seekToMs, seekPosition)
        assertEquals(listOf(firstUrl, secondUrl), call.urls)
        assertEquals(listOf("1", "2"), call.refreshDescriptor!!.fileIds)
        assertEquals(listOf(10_000L, 20_000L), call.partDurationsMs)
        val selection = AutoPlaybackResolver.resolve(call.urls, call.partDurationsMs, seekPosition)!!
        assertEquals(1, selection.startIndex)
        assertEquals(5_000L, selection.startPositionMs)
    }

    @Test
    fun `orchestrator refreshes expired URL once through resolver and production loader`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(audioResponse("refreshed-audio"))
        server.start()
        var resolutions = 0
        val gateway = object : RealDebridAudioGateway {
            override suspend fun resolveSingle(torrentId: String, fileId: Int): RealDebridAudioResolution {
                resolutions++
                return RealDebridAudioResolution(fileId, server.url(if (resolutions == 1) "/expired.m4b" else "/fresh.m4b").toString())
            }
            override suspend fun resolveMultipart(torrentId: String, fileIds: List<Int>) = error("not used")
        }
        val resolver = DefaultAudiobookStreamResolver(tokens(), noOpTorBox(), gateway)
        val initial = resolver.resolve(item(30, "https://example.test/initial.m4b").copy(source = ContentSource.REAL_DEBRID, realDebridTorrentId = "torrent-30", realDebridFileId = 7)) as AudiobookStreamResult.Playable
        val session = StreamRefreshSessionController()
        session.beginExplicitLoad(initial.refreshDescriptor)
        val loaded = mutableListOf<String>()
        suspend fun productionLoader(playable: AudiobookStreamResult.Playable, position: Long, generation: Long) {
            loaded += playable.urls.map { url -> client.newCall(Request.Builder().url(url).build()).execute().use { response -> response.code.toString() + ":" + (response.body?.string() ?: "") } }
            assertEquals(42_500L, position)
            assertEquals(1L, generation)
        }
        val initialResponse = client.newCall(Request.Builder().url(initial.urls.single()).build()).execute().use { it.code }
        val port = object : PlayerErrorRecoveryPort {
            override fun currentBookPositionMs() = 42_500L
            override suspend fun resolve(descriptor: StreamRefreshDescriptor) = resolver.refresh(descriptor)
            override suspend fun load(request: PlayerRecoveryLoadRequest) = productionLoader(request.playable, request.positionMs, request.generation)
        }
        val recovery = ForgePlayerManager.createPlayerErrorRecoveryControllerForTest(port)
        recovery.beginExplicitLoad(initial.refreshDescriptor)
        val error = httpError(initialResponse)
        assertEquals(PlaybackRecoveryOutcome.RECOVERED, recovery.recover(error, playWhenReady = true))
        assertEquals(listOf("200:refreshed-audio"), loaded)
        assertEquals("/expired.m4b", server.takeRequest().path)
        assertEquals("/fresh.m4b", server.takeRequest().path)
        assertEquals(2, resolutions)
        assertEquals(PlaybackRecoveryOutcome.NOT_ELIGIBLE, recovery.recover(error, playWhenReady = true))
        assertEquals(2, resolutions)
    }

    @Test
    fun `second endpoint failure consumes gate and does not loop`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        server.start()
        var refreshResolutions = 0
        val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, "torrent-40", listOf("8"))
        val gateway = object : RealDebridAudioGateway {
            override suspend fun resolveSingle(torrentId: String, fileId: Int): RealDebridAudioResolution {
                refreshResolutions++
                return RealDebridAudioResolution(fileId, server.url("/still-expired.m4b").toString())
            }
            override suspend fun resolveMultipart(torrentId: String, fileIds: List<Int>) = error("not used")
        }
        val resolver = DefaultAudiobookStreamResolver(tokens(), noOpTorBox(), gateway)
        val session = StreamRefreshSessionController()
        session.beginExplicitLoad(descriptor)
        val loadedCodes = mutableListOf<Int>()
        val loader: suspend (AudiobookStreamResult.Playable, Long, Long) -> Unit = { playable, _, _ ->
            loadedCodes += client.newCall(Request.Builder().url(playable.urls.single()).build()).execute().use { it.code }
        }
        val port = object : PlayerErrorRecoveryPort {
            override fun currentBookPositionMs() = 9_000L
            override suspend fun resolve(descriptor: StreamRefreshDescriptor) = resolver.refresh(descriptor)
            override suspend fun load(request: PlayerRecoveryLoadRequest) {
                loadedCodes += client.newCall(Request.Builder().url(request.playable.urls.single()).build()).execute().use { it.code }
            }
        }
        val recovery = ForgePlayerManager.createPlayerErrorRecoveryControllerForTest(port)
        recovery.beginExplicitLoad(descriptor)
        val error = httpError(403)
        assertEquals(PlaybackRecoveryOutcome.RECOVERED, recovery.recover(error, playWhenReady = false))
        assertEquals(listOf(403), loadedCodes)
        assertEquals("/still-expired.m4b", server.takeRequest().path)
        assertEquals(1, refreshResolutions)
        assertEquals(PlaybackRecoveryOutcome.NOT_ELIGIBLE, recovery.recover(error, playWhenReady = false))
        assertEquals(listOf(403), loadedCodes)
    }

    private fun httpError(code: Int): PlaybackException {
        val source = HttpDataSource.InvalidResponseCodeException(code, "status", null, emptyMap(), DataSpec(Uri.parse("https://example.test/audio")), byteArrayOf())
        return ExoPlaybackException.createForSource(source, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
    }
    private fun coordinator(resolver: AudiobookStreamResolver, source: LibraryItemEntity, calls: MutableList<PlaybackCall>, progress: ProgressEntity? = null) =
        AudiobookPlaybackCoordinator(resolver, { UserSettingsEntity() }, { progress }, { calls += it }, { false })
    private fun audioResponse(body: String) = MockResponse().setResponseCode(200).setHeader("Content-Type", "audio/mp4").setBody(body)
    private fun tokens() = object : TokenProvider {
        override val tokenChanges = flowOf(0L)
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
