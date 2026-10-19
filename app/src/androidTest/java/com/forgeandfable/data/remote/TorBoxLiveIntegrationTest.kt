package com.forgeandfable.data.remote

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.data.remote.auth.EncryptedTokenProvider
import com.forgeandfable.data.remote.auth.TokenInterceptor
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.di.AppModule
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Opt-in, read-only checks against the account saved on the test emulator.
 * Run with -e forgeLiveTorBox true. Never prints keys, URLs, hashes, or response bodies.
 */
class TorBoxLiveIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Before fun requireExplicitOptIn() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("forgeLiveTorBox") == "true")
    }

    private fun report(message: String) {
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "QA: $message\n") })
    }

    private suspend fun clients(): Triple<EncryptedTokenProvider, OkHttpClient, TorBoxRepository> {
        val tokens = EncryptedTokenProvider(context)
        assertTrue("A saved TorBox key is required", !tokens.getToken().isNullOrBlank())
        val client = OkHttpClient.Builder()
            .addInterceptor(TokenInterceptor(tokens))
            .callTimeout(30, TimeUnit.SECONDS).build()
        return Triple(tokens, client, TorBoxRepository(AppModule.provideTorBoxApi(client)))
    }

    @Test fun savedAuthenticationAndCachedAudioRangeDownload() = runBlocking {
        var stage = "setup"
        try {
            val (tokens, _, repository) = clients()
            stage = "saved authentication"
            assertTrue(repository.checkAuth(tokens.getToken()!!).getOrThrow())
            report("Saved TorBox authentication passed")
            stage = "cached audio listing"
            val torrents = repository.fetchRawTorrents(bypassCache = true).getOrThrow()
            val candidate = torrents.firstOrNull { torrent ->
                torrent.downloadPresent == true && torrent.files.orEmpty().any {
                    it.name.endsWith(".m4b", true) || it.name.endsWith(".mp3", true)
                }
            }
            assertTrue("Account must contain cached audio", candidate != null)
            val file = candidate!!.files!!.filter {
                it.name.endsWith(".m4b", true) || it.name.endsWith(".mp3", true)
            }.minBy { it.size ?: Long.MAX_VALUE }
            report("Live torrent list parsed; cached audio found")
            stage = "download URL resolution"
            val url = repository.resolveDownloadUrl(tokens.getToken()!!, candidate.id, file.id, null)
                .getOrThrow().url
            assertTrue("Resolved audio must use HTTPS", url.startsWith("https://"))
            // A separate client ensures provider Authorization is never sent to the CDN.
            val downloadClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
            stage = "ranged media transfer"
            downloadClient.newCall(Request.Builder().url(url)
                .header("Range", "bytes=0-65535").build()).execute().use { response ->
                report("Media range request HTTP ${response.code}")
                assertTrue("Media request failed", response.isSuccessful)
                val count = response.body!!.byteStream().read(ByteArray(65536))
                assertTrue("Audio response must contain bytes", count > 0)
                report("HTTPS media transfer passed; response contained audio bytes")
            }
        } catch (error: Throwable) {
            throw AssertionError("Live TorBox stage '$stage' failed (${error.javaClass.simpleName}); sensitive response omitted")
        }
    }

    @Test fun cacheCheckRecognizesTorrentAlreadyReadyInAccount() = runBlocking {
        var stage = "setup"
        try {
            val (_, client, repository) = clients()
            stage = "known ready torrent"
            val torrent = repository.fetchRawTorrents(bypassCache = true).getOrThrow()
                .first { it.downloadPresent == true && !it.hash.isNullOrBlank() }
            stage = "cache response shape"
            client.newCall(Request.Builder()
                .url("https://api.torbox.app/v1/api/torrents/checkcached?hash=${torrent.hash}")
                .build()).execute().use { response ->
                report("Cache endpoint HTTP ${response.code}")
                val data = Json.parseToJsonElement(response.body!!.string()).jsonObject["data"]
                report("Cache data is object=${data is JsonObject}; contains requested hash=${(data as? JsonObject)?.containsKey(torrent.hash) == true}; contains cached field=${(data as? JsonObject)?.containsKey("cached") == true}")
            }
            stage = "production cache mapping"
            val cached = repository.checkCached(torrent.hash!!).getOrThrow()
            report("Production cache result for known ready torrent=$cached")
            assertTrue("Known ready torrent must be recognized as cached", cached)
        } catch (error: Throwable) {
            throw AssertionError("Live TorBox stage '$stage' failed (${error.javaClass.simpleName}); sensitive response omitted")
        }
    }
}
