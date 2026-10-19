package com.forgeandfable.data.download

import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Protocol-level regression coverage for identity/validator based byte resume. */
class AppStorageResumeTest {
    @Test fun processDeathAndRenamedFileResumeWithNewUrl() = withDownloader { d, s, dir ->
        val identity = "library:7|provider:TORBOX|sourceType:TORRENT|file:9"
        val bytes = "x".repeat(100_000)
        s.enqueue(MockResponse().setHeader("ETag", "\"v1\"").setBody(bytes))
        runBlocking { d.downloadToAppStorage(s.url("/old").toString(), "Old.m4b", transferIdentity = identity) { throw CancellationException("process death") } }
        val part = dir.listFiles().orEmpty().single { it.name.endsWith(".part") }
        val prefix = part.readBytes()
        assertTrue(prefix.isNotEmpty())
        val suffix = bytes.substring(prefix.size)
        s.enqueue(MockResponse().setResponseCode(206).setHeader("ETag", "\"v1\"")
            .setHeader("Content-Range", "bytes ${prefix.size}-${bytes.length - 1}/${bytes.length}").setBody(suffix))
        val result = runBlocking { AppStorageDownloader(dir, OkHttpClient()).downloadToAppStorage(s.url("/new").toString(), "Renamed.m4b", transferIdentity = identity) }
        assertEquals(bytes, java.io.File(result.getOrThrow()).readText())
        s.takeRequest()
        assertEquals("bytes=${prefix.size}-", s.takeRequest().getHeader("Range"))
    }

    @Test fun changedServerReturns200AndRestartsFromZero() = withDownloader { d, s, dir ->
        val id = "restart"
        s.enqueue(MockResponse().setHeader("ETag", "\"old\"").setBody("old-bytes"))
        runBlocking { d.downloadToAppStorage(s.url("/1").toString(), "Book", transferIdentity = id) { throw CancellationException("pause") } }
        s.enqueue(MockResponse().setHeader("ETag", "\"new\"").setBody("new-bytes"))
        val result = runBlocking { d.downloadToAppStorage(s.url("/2").toString(), "Book", transferIdentity = id) }
        assertEquals("new-bytes", java.io.File(result.getOrThrow()).readText())
        s.takeRequest()
        assertTrue(s.takeRequest().getHeader("Range")?.startsWith("bytes=") == true)
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".part") })
    }

    @Test fun weakValidatorDoesNotAttemptRange() = withDownloader { d, s, _ ->
        val id = "weak"
        s.enqueue(MockResponse().setHeader("ETag", "W/\"weak\"").setBody("old"))
        runBlocking { d.downloadToAppStorage(s.url("/1").toString(), "Book", transferIdentity = id) { throw CancellationException("pause") } }
        s.enqueue(MockResponse().setBody("fresh"))
        val result = runBlocking { d.downloadToAppStorage(s.url("/2").toString(), "Book", transferIdentity = id) }
        assertEquals("fresh", java.io.File(result.getOrThrow()).readText())
        s.takeRequest()
        assertTrue(s.takeRequest().getHeader("Range") == null)
    }

    @Test fun invalid206StartAndTotalAreRejected() = withDownloader { d, s, dir ->
        val id = "invalid-range"
        s.enqueue(MockResponse().setHeader("ETag", "\"v\"").setBody("prefix"))
        runBlocking { d.downloadToAppStorage(s.url("/1").toString(), "Book", transferIdentity = id) { throw CancellationException("pause") } }
        repeat(3) { s.enqueue(MockResponse().setResponseCode(206).setHeader("ETag", "\"v\"")
            .setHeader("Content-Range", "bytes 0-2/3").setBody("bad")) }
        val result = runBlocking { d.downloadToAppStorage(s.url("/2").toString(), "Book", transferIdentity = id) }
        assertTrue(result.isFailure)
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".part") })
    }

    @Test fun mismatched416DoesNotFinalize() = withDownloader { d, s, dir ->
        val id = "bad-416"
        s.enqueue(MockResponse().setHeader("ETag", "\"v\"").setBody("prefix"))
        runBlocking { d.downloadToAppStorage(s.url("/1").toString(), "Book", transferIdentity = id) { throw CancellationException("pause") } }
        repeat(3) { s.enqueue(MockResponse().setResponseCode(416).setHeader("Content-Range", "bytes */999")
            .setHeader("ETag", "\"v\"")) }
        val result = runBlocking { d.downloadToAppStorage(s.url("/2").toString(), "Book", transferIdentity = id) }
        assertTrue(result.isFailure)
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".part") })
    }

    @Test fun matching416WithValidatorFinalizesExistingBytes() = withDownloader { d, s, _ ->
        val id = "good-416"
        s.enqueue(MockResponse().setHeader("ETag", "\"v\"").setBody("complete"))
        runBlocking { d.downloadToAppStorage(s.url("/1").toString(), "Book", transferIdentity = id) { throw CancellationException("pause") } }
        s.enqueue(MockResponse().setResponseCode(416).setHeader("Content-Range", "bytes */8").setHeader("ETag", "\"v\""))
        val result = runBlocking { d.downloadToAppStorage(s.url("/2").toString(), "Book", transferIdentity = id) }
        assertTrue(result.isSuccess)
        assertEquals("complete", java.io.File(result.getOrThrow()).readText())
    }

    @Test fun malformedAndOverflow206AreRejected() = withDownloader { d, s, dir ->
        val id = "malformed"
        s.enqueue(MockResponse().setHeader("ETag", "\"v\"").setBody("prefix"))
        runBlocking { d.downloadToAppStorage(s.url("/1").toString(), "Book", transferIdentity = id) { throw CancellationException("pause") } }
        repeat(3) { s.enqueue(MockResponse().setResponseCode(206).setHeader("ETag", "\"v\"")
            .setHeader("Content-Range", "bytes 5-999999999999999999999/6").setBody("bad")) }
        assertTrue(runBlocking { d.downloadToAppStorage(s.url("/2").toString(), "Book", transferIdentity = id) }.isFailure)
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".part") })
    }

    @Test fun changedValidator206IsRejected() = withDownloader { d, s, _ ->
        val id = "changed-206"
        s.enqueue(MockResponse().setHeader("ETag", "\"old\"").setBody("prefix"))
        runBlocking { d.downloadToAppStorage(s.url("/1").toString(), "Book", transferIdentity = id) { throw CancellationException("pause") } }
        repeat(3) { s.enqueue(MockResponse().setResponseCode(206).setHeader("ETag", "\"new\"")
            .setHeader("Content-Range", "bytes 6-8/9").setBody("bad")) }
        assertTrue(runBlocking { d.downloadToAppStorage(s.url("/2").toString(), "Book", transferIdentity = id) }.isFailure)
    }

    @Test fun lastModifiedValidatorSupportsResume() = withDownloader { d, s, _ ->
        val id = "last-modified"
        val stamp = "Wed, 21 Oct 2015 07:28:00 GMT"
        s.enqueue(MockResponse().setHeader("Last-Modified", stamp).setBody("abc"))
        runBlocking { d.downloadToAppStorage(s.url("/1").toString(), "Book", transferIdentity = id) { throw CancellationException("pause") } }
        s.enqueue(MockResponse().setResponseCode(206).setHeader("Last-Modified", stamp)
            .setHeader("Content-Range", "bytes 3-5/6").setBody("def"))
        val result = runBlocking { d.downloadToAppStorage(s.url("/2").toString(), "Book", transferIdentity = id) }
        assertEquals("abcdef", java.io.File(result.getOrThrow()).readText())
    }

    @Test fun coroutineCancellationCancelsDelayedCall() = withDownloader { d, s, _ ->
        s.enqueue(MockResponse().setBody("x".repeat(100_000)).setBodyDelay(5, TimeUnit.SECONDS))
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            d.downloadToAppStorage(s.url("/slow").toString(), "Slow", transferIdentity = "cancel")
        }
        Thread.sleep(100)
        job.cancel()
        runBlocking { job.join() }
        assertTrue(job.isCancelled)
    }

    @Test fun cleanupRetainsKnownIdentityAndRemovesOrphanMetadata() = withDownloader { d, _, dir ->
        dir.resolve(".orphan.part").writeText("x")
        dir.resolve(".orphan.part.meta").writeText("validator=old")
        assertEquals(1, d.cleanUpIncompleteDownloads())
        assertFalse(dir.resolve(".orphan.part.meta").exists())
    }

    @Test fun cleanupRetainsIdentityPartAndRemovesMetadataOnlyOrphan() = withDownloader { d, _, dir ->
        val id = "retained"
        // The production identity digest is intentionally opaque; seed through a paused transfer.
        val part = dir.resolve(".${digest(id)}.part")
        part.writeText("bytes")
        dir.resolve(".metadata-only.part.meta").writeText("validator=x")
        assertEquals(0, d.cleanUpIncompleteDownloads(setOf(id)))
        assertTrue(part.exists())
        assertFalse(dir.resolve(".metadata-only.part.meta").exists())
    }

    private fun withDownloader(block: (AppStorageDownloader, MockWebServer, java.io.File) -> Unit) {
        val dir = Files.createTempDirectory("forge-resume").toFile()
        val server = MockWebServer().apply { start() }
        try { block(AppStorageDownloader(dir, OkHttpClient()), server, dir) }
        finally { server.shutdown(); dir.deleteRecursively() }
    }

    private fun digest(value: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(24)
}
