package com.forgeandfable.data.download

import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.ForgeAndFableApp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Run prepare, force-stop the target process, then run resume. Never contacts a provider. */
class DownloadProcessResumeTest {
    @Test fun stagedProcessResume() = runBlocking {
        val stage = InstrumentationRegistry.getArguments().getString("forgeResumeStage")
        assumeTrue(stage == "prepare" || stage == "resume")
        val app = ApplicationProvider.getApplicationContext<ForgeAndFableApp>()
        val fixture = LibraryItemEntity(
            id = 99001, title = "Byte resume QA fixture", author = "Local test",
            mediaType = MediaType.AUDIOBOOK, format = MediaFormat.MP3,
            source = ContentSource.TORBOX, sourceId = "torbox:99001",
            torBoxTorrentId = 99001, torBoxFileId = 1, downloadStatus = DownloadStatus.PAUSED,
        )
        val existing = app.libraryRepository.getById(fixture.id)
        assertTrue("Reserved QA row is occupied", existing == null || existing.sourceId == fixture.sourceId)
        val identity = TransferIdentityPolicy.forItem(fixture, "TORBOX", 1)
        val digest = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(24)
        val part = File(app.appStorageDownloader.managedDownloadsDirectory, ".$digest.part")
        val bytes = "0123456789abcdef".repeat(65_536)
        val server = MockWebServer().apply { start() }
        try {
            if (stage == "prepare") {
                app.libraryRepository.insert(fixture)
                server.enqueue(MockResponse().setHeader("ETag", "\"fixture-v1\"").setBody(bytes))
                val result = app.appStorageDownloader.downloadToAppStorage(
                    server.url("/before-restart").toString(), "resume-qa-before.mp3", transferIdentity = identity,
                ) { throw CancellationException("QA pause") }
                assertTrue(result.isFailure)
                assertTrue(part.length() in 1 until bytes.length.toLong())
                assertTrue(File(part.path + ".meta").isFile)
                report("Prepared ${part.length()} durable bytes for process restart")
            } else {
                // Allow application recovery to run before checking retained bytes.
                delay(1_000)
                assertNotNull("Prepare stage must run first", existing)
                val retained = part.length()
                assertTrue("Startup discarded paused bytes", retained in 1 until bytes.length.toLong())
                server.enqueue(MockResponse().setResponseCode(206).setHeader("ETag", "\"fixture-v1\"")
                    .setHeader("Content-Range", "bytes $retained-${bytes.length - 1}/${bytes.length}")
                    .setBody(bytes.substring(retained.toInt())))
                val result = app.appStorageDownloader.downloadToAppStorage(
                    server.url("/refreshed-url").toString(), "resume-qa-renamed.mp3", transferIdentity = identity,
                )
                val finalFile = File(result.getOrThrow())
                try {
                    assertEquals(bytes, finalFile.readText())
                    assertEquals("bytes=$retained-", server.takeRequest().getHeader("Range"))
                    assertFalse(part.exists())
                    report("Resumed $retained retained bytes; verified all ${bytes.length} bytes after app restart")
                } finally {
                    finalFile.delete()
                    app.libraryRepository.delete(fixture.id)
                }
            }
        } finally {
            server.shutdown()
        }
    }

    private fun report(message: String) = InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
        putString("stream", "RESUME QA: $message\n")
    })
}
