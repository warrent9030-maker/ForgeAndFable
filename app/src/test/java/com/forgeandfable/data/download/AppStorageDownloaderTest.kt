package com.forgeandfable.data.download

import java.nio.file.Files
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStorageDownloaderTest {
    @Test
    fun successfulTransferCommitsNonEmptyFinalFile() = withDownloader { downloader, server, directory ->
        server.enqueue(MockResponse().setBody("audio-bytes"))

        val result = runBlocking {
            downloader.downloadToAppStorage(server.url("/book").toString(), "My Book.m4b")
        }

        assertTrue(result.isSuccess)
        val completed = java.io.File(result.getOrThrow())
        assertEquals("audio-bytes", completed.readText())
        assertEquals("My_Book.m4b", completed.name)
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".part") })
    }

    @Test
    fun emptyResponseFailsAndCleansTemporaryFile() = withDownloader { downloader, server, directory ->
        server.enqueue(MockResponse().setBody(""))

        val result = runBlocking {
            downloader.downloadToAppStorage(server.url("/empty").toString(), "Empty.m4b")
        }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("empty file") == true)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun httpFailureDoesNotLeavePlayableOrPartialFile() = withDownloader { downloader, server, directory ->
        server.enqueue(MockResponse().setResponseCode(404).setBody("missing"))

        val result = runBlocking {
            downloader.downloadToAppStorage(server.url("/missing?token=secret").toString(), "Missing.m4b")
        }

        assertTrue(result.isFailure)
        assertFalse(result.exceptionOrNull()?.message.orEmpty().contains("secret"))
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun itemCancellationReturnsFailureAndCleansTemporaryFile() = withDownloader { downloader, server, directory ->
        server.enqueue(MockResponse().setBody("audio-bytes"))

        val result = runBlocking {
            downloader.downloadToAppStorage(server.url("/cancel").toString(), "Cancelled.m4b") {
                throw CancellationException("Download cancelled")
            }
        }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun itemCancellationIsCheckedForUnknownLengthResponses() = withDownloader { downloader, server, directory ->
        server.enqueue(MockResponse().setChunkedBody("audio-bytes", 2))

        var callbacks = 0
        val result = runBlocking {
            downloader.downloadToAppStorage(server.url("/chunked-cancel").toString(), "Chunked.m4b") {
                callbacks++
                throw CancellationException("Download cancelled")
            }
        }

        assertTrue(result.isFailure)
        assertTrue(callbacks > 0)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun repeatedCompletedNameUsesSuffixInsteadOfOverwrite() = withDownloader { downloader, server, _ ->
        server.enqueue(MockResponse().setBody("first"))
        server.enqueue(MockResponse().setBody("second"))

        val first = runBlocking {
            downloader.downloadToAppStorage(server.url("/one").toString(), "Book.m4b")
        }.getOrThrow()
        val second = runBlocking {
            downloader.downloadToAppStorage(server.url("/two").toString(), "Book.m4b")
        }.getOrThrow()

        assertEquals("first", java.io.File(first).readText())
        assertEquals("second", java.io.File(second).readText())
        assertEquals("Book (2).m4b", java.io.File(second).name)
    }

    @Test
    fun overlappingTransfersUseDifferentFinalNames() = withDownloader { downloader, server, directory ->
        server.enqueue(MockResponse().setBody("first").setBodyDelay(100, java.util.concurrent.TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setBody("second").setBodyDelay(100, java.util.concurrent.TimeUnit.MILLISECONDS))

        val paths = runBlocking {
            coroutineScope {
                listOf("/one", "/two").map { endpoint ->
                    async {
                        downloader.downloadToAppStorage(server.url(endpoint).toString(), "Overlap.m4b")
                    }
                }.awaitAll().map { it.getOrThrow() }
            }
        }

        assertEquals(2, paths.toSet().size)
        assertTrue(paths.map { java.io.File(it) }.all { it.isFile && it.length() > 0L })
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".part") })
    }

    @Test
    fun overlappingTransfersSuffixAnAlreadyOccupiedSuggestedName() = withDownloader { downloader, server, directory ->
        directory.resolve("Occupied.m4b").writeText("existing")
        server.enqueue(MockResponse().setBody("first").setBodyDelay(100, java.util.concurrent.TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setBody("second").setBodyDelay(100, java.util.concurrent.TimeUnit.MILLISECONDS))

        val paths = runBlocking {
            coroutineScope {
                listOf("/one", "/two").map { endpoint ->
                    async {
                        downloader.downloadToAppStorage(server.url(endpoint).toString(), "Occupied.m4b")
                    }
                }.awaitAll().map { it.getOrThrow() }
            }
        }

        assertEquals(setOf("Occupied (2).m4b", "Occupied (3).m4b"), paths.map { java.io.File(it).name }.toSet())
        assertEquals("existing", directory.resolve("Occupied.m4b").readText())
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".part") })
    }

    @Test
    fun startupCleanupRemovesOnlyHiddenPartFiles() = withDownloader { downloader, _, directory ->
        directory.resolve(".Book.random.part").writeText("partial")
        directory.resolve("Book.m4b").writeText("complete")
        directory.resolve("notes.part").writeText("user-file")

        assertEquals(1, downloader.cleanUpIncompleteDownloads())
        assertFalse(directory.resolve(".Book.random.part").exists())
        assertTrue(directory.resolve("Book.m4b").exists())
        assertTrue(directory.resolve("notes.part").exists())
    }

    @Test
    fun startupCleanupNeverDeletesAnActiveTransfer() = withDownloader { downloader, server, directory ->
        server.enqueue(
            MockResponse()
                .setBody("audio-bytes")
                .setBodyDelay(250, java.util.concurrent.TimeUnit.MILLISECONDS),
        )

        val result = runBlocking {
            coroutineScope {
                val transfer = async {
                    downloader.downloadToAppStorage(server.url("/active").toString(), "Active.m4b")
                }
                withTimeout(2_000) {
                    while (directory.listFiles().orEmpty().none { it.name.endsWith(".part") }) {
                        delay(10)
                    }
                }
                assertEquals(0, downloader.cleanUpIncompleteDownloads())
                transfer.await()
            }
        }

        assertTrue(result.isSuccess)
        assertEquals("audio-bytes", java.io.File(result.getOrThrow()).readText())
    }

    @Test
    fun resumableTransferUsesValidatorAndAppends206() = withDownloader { downloader, server, directory ->
        server.enqueue(MockResponse().setHeader("ETag", "\"v1\"").setBody("abcdef"))
        val first = runBlocking {
            downloader.downloadToAppStorage(server.url("/resume").toString(), "Resume.m4b", transferIdentity = "stable") { throw CancellationException("pause") }
        }
        assertTrue(first.isFailure)
        val partial = directory.listFiles().orEmpty().single { it.name.endsWith(".part") }
        val retainedLength = partial.length()
        server.enqueue(MockResponse().setResponseCode(206).setHeader("ETag", "\"v1\"").setHeader("Content-Range", "bytes ${partial.length()}-${partial.length() + 2}/9").setBody("ghi"))
        val result = runBlocking { downloader.downloadToAppStorage(server.url("/resume").toString(), "Resume.m4b", transferIdentity = "stable") }
        assertTrue(result.isSuccess)
        assertEquals("abcdefghi", java.io.File(result.getOrThrow()).readText())
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("bytes=$retainedLength-", request.getHeader("Range"))
        assertEquals("\"v1\"", request.getHeader("If-Range"))
    }

    @Test
    fun unsolicited206IsRejectedAndDoesNotAppend() = withDownloader { downloader, server, directory ->
        directory.resolve(".Resume.m4b.deadbeef.part").writeText("old")
        repeat(3) { server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 0-2/3").setBody("new")) }
        val result = runBlocking { downloader.downloadToAppStorage(server.url("/bad").toString(), "Resume.m4b", transferIdentity = "stable") }
        assertTrue(result.isFailure)
        assertEquals("old", directory.resolve(".Resume.m4b.deadbeef.part").readText())
    }

    @Test
    fun unknownSizeReportsBytesAndFinalizationBeforeCommitting() = withDownloader { downloader, server, directory ->
        server.enqueue(MockResponse().setChunkedBody("audio-bytes", 2))
        val events = mutableListOf<TransferProgress>()
        val result = runBlocking {
            downloader.downloadToAppStorage(server.url("/chunked").toString(), "Chunked.m4b", onTransfer = {
                events += it
                if (it.finalizing) assertFalse(directory.resolve("Chunked.m4b").exists())
            })
        }
        assertTrue(result.isSuccess)
        assertTrue(events.any { it.bytesRead > 0 && it.totalBytes == null && !it.finalizing })
        assertEquals(11L, events.last().bytesRead)
        assertTrue(events.last().finalizing)
    }

    private fun withDownloader(
        block: (AppStorageDownloader, MockWebServer, java.io.File) -> Unit,
    ) {
        val directory = Files.createTempDirectory("forge-downloader").toFile()
        val server = MockWebServer()
        server.start()
        try {
            block(AppStorageDownloader(directory, OkHttpClient()), server, directory)
        } finally {
            server.shutdown()
            directory.deleteRecursively()
        }
    }
}
