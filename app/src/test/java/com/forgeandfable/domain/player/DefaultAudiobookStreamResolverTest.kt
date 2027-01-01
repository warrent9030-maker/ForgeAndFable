package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.net.SocketTimeoutException

class DefaultAudiobookStreamResolverTest {
    private val torCalls = mutableListOf<Triple<TorBoxSourceType, Int, Int>>()
    private val rdCalls = mutableListOf<Pair<String, List<Int>>>()
    private var torFailure: Exception? = null
    private var rdFailure: Exception? = null
    private var cancelTor = false
    private val torGateway = TorBoxAudioGateway { _, subtype, item, file ->
        torCalls += Triple(subtype, item, file)
        if (cancelTor) throw CancellationException("cancel")
        torFailure?.let { throw it }
        "https://cdn.test/$file.m4b"
    }
    private val rdGateway = object : RealDebridAudioGateway {
        override suspend fun resolveSingle(torrentId: String, fileId: Int): RealDebridAudioResolution {
            rdCalls += torrentId to listOf(fileId)
            rdFailure?.let { throw it }
            return RealDebridAudioResolution(fileId, "https://cdn.test/$fileId.m4b")
        }
        override suspend fun resolveMultipart(torrentId: String, fileIds: List<Int>): List<RealDebridAudioResolution> {
            rdCalls += torrentId to fileIds
            rdFailure?.let { throw it }
            return fileIds.map { RealDebridAudioResolution(it, "https://cdn.test/$it.m4b") }
        }
    }
    private var torToken: String? = "tor-secret"
    private var rdToken: String? = "rd-secret"
    private val tokens = object : TokenProvider {
        override val tokenChanges = flowOf(0L)
        override suspend fun getToken() = torToken
        override suspend fun saveToken(token: String) = Unit
        override suspend fun clearToken() = Unit
        override suspend fun getToken(provider: DebridProviderKey) = rdToken
        override suspend fun saveToken(provider: DebridProviderKey, token: String) = Unit
        override suspend fun clearToken(provider: DebridProviderKey) = Unit
    }
    private fun resolver() = DefaultAudiobookStreamResolver(tokens, torGateway, rdGateway)

    @Test fun directSupportedFormatAcceptsExtensionlessHttpAndHasNoRefreshDescriptor() = runTest {
        val extensionResult = resolver().resolve(item("https://cdn.test/book.m4b?sig=secret")) as AudiobookStreamResult.Playable
        assertEquals(null, extensionResult.refreshDescriptor)
        val formatResult = resolver().resolve(item("https://site.test/page", format = MediaFormat.MP3)) as AudiobookStreamResult.Playable
        assertEquals(null, formatResult.refreshDescriptor)
        assertEquals(AudiobookStreamResult.NoPlayableAudio, resolver().resolve(item("magnet:?xt=urn:btih:x", format = MediaFormat.MP3)))
    }

    @Test fun directTrustedProviderMetadataAcceptsGenericUrlButOrdinaryFormatDoesNot() = runTest {
        val torBoxTrusted = item(
            "https://provider.test/download",
            format = MediaFormat.M4B,
            parts = listOf(DebridAudioPart(4, "book", format = MediaFormat.M4B, provider = DebridAudioProvider.TORBOX)),
        )
        val realDebridTrusted = item(
            "https://provider.test/stream",
            format = MediaFormat.MP3,
            parts = listOf(DebridAudioPart(5, "book", format = MediaFormat.MP3, provider = DebridAudioProvider.REAL_DEBRID)),
        )
        assertTrue(resolver().resolve(torBoxTrusted) is AudiobookStreamResult.Playable)
        assertTrue(resolver().resolve(realDebridTrusted) is AudiobookStreamResult.Playable)
        assertTrue(resolver().resolve(item("https://site.test/page", format = MediaFormat.M4B)) is AudiobookStreamResult.Playable)
        assertEquals(
            AudiobookStreamResult.NoPlayableAudio,
            resolver().resolve(
                item(
                    "magnet:?xt=urn:btih:x",
                    parts = listOf(DebridAudioPart(4, "book", format = MediaFormat.M4B, provider = DebridAudioProvider.TORBOX)),
                ),
            ),
        )
    }

    @Test fun missingTorBoxTokenIsTypedProviderUnavailable() = runTest {
        torToken = null

        assertEquals(
            AudiobookStreamResult.ProviderUnavailable("TorBox"),
            resolver().resolve(
                item(
                    "",
                    ContentSource.TORBOX,
                    "torbox:torrent:42:9",
                    parts = listOf(part(9, DebridAudioProvider.TORBOX)),
                ),
            ),
        )
    }

    @Test fun missingRealDebridTokenIsTypedProviderUnavailable() = runTest {
        rdToken = null

        assertEquals(
            AudiobookStreamResult.ProviderUnavailable("Real-Debrid"),
            resolver().resolve(item("", ContentSource.REAL_DEBRID, "rd", rdTorrent = "torrent", rdFile = 7)),
        )
    }

    @Test fun torboxSingleAndRefreshPreserveSubtypeAndExactId() = runTest {
        val source = item("", ContentSource.TORBOX, "torbox:usenet:42:9", parts = listOf(part(9, DebridAudioProvider.TORBOX)))
        val initial = resolver().resolve(source) as AudiobookStreamResult.Playable
        val descriptor = initial.refreshDescriptor!!
        assertEquals(TorBoxSourceType.USENET, descriptor.torBoxSourceType)
        assertEquals(listOf("9"), descriptor.fileIds)
        torCalls.clear()
        resolver().refresh(descriptor)
        assertEquals(listOf(Triple(TorBoxSourceType.USENET, 42, 9)), torCalls)
    }

    @Test fun realDebridSingleUsesExactIdAndRefresh() = runTest {
        val source = item("", ContentSource.REAL_DEBRID, "rd", rdTorrent = "torrent", rdFile = 77)
        val initial = resolver().resolve(source) as AudiobookStreamResult.Playable
        assertEquals(listOf("77"), initial.refreshDescriptor!!.fileIds)
        rdCalls.clear(); resolver().refresh(initial.refreshDescriptor!!)
        assertEquals(listOf("torrent" to listOf(77)), rdCalls)
    }

    @Test fun multipartPreservesRequestedOrderAndAlignedDurations() = runTest {
        val raw = DebridAudioParts.encode(listOf(part(2, DebridAudioProvider.REAL_DEBRID), part(1, DebridAudioProvider.REAL_DEBRID)))
        val source = item("", ContentSource.REAL_DEBRID, "rd", rdTorrent = "t", parts = DebridAudioParts.decode(raw), durations = "[20,10]")
        val result = resolver().resolve(source) as AudiobookStreamResult.Playable
        assertEquals(listOf(1, 2), rdCalls.single().second)
        assertEquals(listOf("1", "2"), result.stablePartIds)
        assertEquals(listOf(20L, 10L), result.partDurationsMs)
    }

    @Test fun `extensionless signed direct URL is accepted for supported audio format`() = runTest {
        val result = resolver().resolve(item("https://cdn.test/signed-token?expires=123", format = MediaFormat.M4B))
        assertTrue(result is AudiobookStreamResult.Playable)
    }

    @Test fun `extensionless direct URL remains rejected for unknown format`() = runTest {
        assertEquals(AudiobookStreamResult.NoPlayableAudio, resolver().resolve(item("https://site.test/page?opaque=1", format = MediaFormat.UNKNOWN)))
    }

    @Test fun `external cleartext direct URL is rejected`() = runTest {
        assertEquals(
            AudiobookStreamResult.NoPlayableAudio,
            resolver().resolve(item("http://audio.example/book.m4b", format = MediaFormat.M4B)),
        )
    }

    @Test fun `multipart missing durations is still playable for progressive discovery`() = runTest {
        val raw = DebridAudioParts.encode(
            listOf(part(2, DebridAudioProvider.REAL_DEBRID), part(1, DebridAudioProvider.REAL_DEBRID)),
        )
        val result = resolver().resolve(
            item("", ContentSource.REAL_DEBRID, "rd", rdTorrent = "t", parts = DebridAudioParts.decode(raw)),
        ) as AudiobookStreamResult.Playable
        assertEquals(listOf("1", "2"), result.stablePartIds)
        assertEquals(2, result.urls.size)
        assertTrue(result.partDurationsMs.isEmpty())
        assertEquals(emptyList<Long>(), result.refreshDescriptor!!.partDurationsMs)
    }

    @Test fun `torbox multipart production shape without durations is playable`() = runTest {
        val parts = listOf(
            part(9, DebridAudioProvider.TORBOX),
            part(10, DebridAudioProvider.TORBOX),
        )
        val source = item(
            "",
            ContentSource.TORBOX,
            "torbox:torrent:42",
            parts = parts,
        ).copy(torBoxFileId = null, localPartDurationsMs = null)
        val result = resolver().resolve(source) as AudiobookStreamResult.Playable
        assertEquals(listOf("9", "10"), result.stablePartIds)
        assertEquals(2, result.urls.size)
        assertTrue(result.partDurationsMs.isEmpty())
    }

    @Test fun `multipart wrong length durations remain non playable`() = runTest {
        val raw = DebridAudioParts.encode(
            listOf(part(1, DebridAudioProvider.REAL_DEBRID), part(2, DebridAudioProvider.REAL_DEBRID)),
        )
        val result = resolver().resolve(
            item(
                "",
                ContentSource.REAL_DEBRID,
                "rd",
                rdTorrent = "t",
                parts = DebridAudioParts.decode(raw),
                durations = "[1000]",
            ),
        )
        assertEquals(AudiobookStreamResult.NoPlayableAudio, result)
    }

    @Test fun malformedOrDuplicateIdsAreRejected() = runTest {
        val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, "t", listOf("1", "x"))
        assertEquals(AudiobookStreamResult.NoPlayableAudio, resolver().refresh(descriptor))
        assertEquals(AudiobookStreamResult.NoPlayableAudio, resolver().refresh(descriptor.copy(fileIds = listOf("1", "1"))))
    }

    @Test fun `stream failure log line omits bare token messages`() {
        val line = streamFailureLogLine(IllegalStateException("rd-secret"))

        assertTrue(line.contains("IllegalStateException"))
        assertFalse(line.contains("rd-secret"))
    }

    @Test fun `stream failure log line omits query token urls`() {
        val line = streamFailureLogLine(IllegalStateException("https://x.test/requestdl?token=abc"))

        assertTrue(line.contains("IllegalStateException"))
        assertFalse(line.contains("https://x.test/requestdl"))
        assertFalse(line.contains("x.test"))
        assertFalse(line.contains("token"))
        assertFalse(line.contains("abc"))
    }

    @Test fun `stream failure log line omits json input bodies`() {
        val error = IllegalArgumentException(
            """Unexpected JSON token: JSON input: {"download":"https://h.download.real-debrid.com/d/ABC/book.m4b"}""",
        )
        val line = streamFailureLogLine(error)

        assertTrue(line.contains("IllegalArgumentException"))
        assertFalse(line.contains("ABC"))
        assertFalse(line.contains("book.m4b"))
        assertFalse(line.contains("real-debrid.com"))
        assertFalse(line.contains("JSON input"))
    }

    @Test fun `stream failure log line includes http status codes but not response bodies`() {
        val unauthorized = streamFailureLogLine(
            HttpException(Response.error<String>(401, "body token=unauth-secret".toResponseBody())),
        )
        assertTrue(unauthorized.contains("HttpException(401)"))
        assertFalse(unauthorized.contains("body"))
        assertFalse(unauthorized.contains("unauth-secret"))

        val rateLimited = streamFailureLogLine(
            HttpException(Response.error<String>(429, "body token=rate-secret".toResponseBody())),
        )
        assertTrue(rateLimited.contains("HttpException(429)"))
        assertFalse(rateLimited.contains("body"))
        assertFalse(rateLimited.contains("rate-secret"))
    }

    @Test fun `stream failure log line keeps cause class chain without messages`() {
        val wrappedHttp = streamFailureLogLine(
            IllegalStateException(
                "Real-Debrid did not return a link for Secret Book.m4b",
                HttpException(Response.error<String>(429, "body token=rate-secret".toResponseBody())),
            ),
        )
        assertTrue(wrappedHttp.contains("IllegalStateException"))
        assertTrue(wrappedHttp.contains("HttpException(429)"))
        assertFalse(wrappedHttp.contains("Real-Debrid"))
        assertFalse(wrappedHttp.contains("Secret Book.m4b"))
        assertFalse(wrappedHttp.contains("rate-secret"))

        val wrappedTimeout = streamFailureLogLine(
            IllegalStateException(
                "rd-secret",
                SocketTimeoutException("https://h.download.real-debrid.com/d/ABC/book.m4b"),
            ),
        )
        assertTrue(wrappedTimeout.contains("IllegalStateException"))
        assertTrue(wrappedTimeout.contains("SocketTimeoutException"))
        assertFalse(wrappedTimeout.contains("rd-secret"))
        assertFalse(wrappedTimeout.contains("ABC"))
        assertFalse(wrappedTimeout.contains("book.m4b"))
    }

    @Test fun providerExceptionsSanitizedAndCancellationPropagates() = runTest {
        rdFailure = IllegalStateException("rd-secret")
        val failed = resolver().refresh(StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, "t", listOf("1"))) as AudiobookStreamResult.ResolutionFailed
        assertTrue(!failed.userMessage.contains("rd-secret"))
        cancelTor = true
        try {
            resolver().refresh(StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.TORBOX, "1", listOf("2"), TorBoxSourceType.TORRENT))
            throw AssertionError("expected cancellation")
        } catch (_: CancellationException) { }
    }

    @Test fun `alignRealDebridResolutions restores requested file id order`() {
        val shuffled = listOf(
            RealDebridAudioResolution(5, "https://cdn.test/5.m4b"),
            RealDebridAudioResolution(10, "https://cdn.test/10.m4b"),
        )
        val aligned = alignRealDebridResolutions(listOf(10, 5), shuffled)!!
        assertEquals(listOf(10, 5), aligned.map { it.fileId })
        assertEquals(
            listOf("https://cdn.test/10.m4b", "https://cdn.test/5.m4b"),
            aligned.map { it.url },
        )
        assertEquals(null, alignRealDebridResolutions(listOf(10, 99), shuffled))
    }

    private fun part(id: Int, provider: DebridAudioProvider) = DebridAudioPart(id, "part-$id", provider = provider)
    private fun item(url: String, source: ContentSource = ContentSource.CUSTOM_SCRAPER, sourceId: String = "id", format: MediaFormat = MediaFormat.UNKNOWN, parts: List<DebridAudioPart> = emptyList(), rdTorrent: String? = null, rdFile: Int? = null, durations: String? = null) = LibraryItemEntity(
        title = "Book", author = "Author", mediaType = MediaType.AUDIOBOOK, format = format, source = source, sourceId = sourceId, remoteUrl = url, downloadStatus = DownloadStatus.NONE,
        torBoxAudioParts = parts.takeIf { it.isNotEmpty() }?.let(DebridAudioParts::encode), torBoxTorrentId = sourceId.split(':').getOrNull(2)?.toIntOrNull() ?: sourceId.toIntOrNull(), realDebridTorrentId = rdTorrent, realDebridFileId = rdFile, localPartDurationsMs = durations,
    )
}
