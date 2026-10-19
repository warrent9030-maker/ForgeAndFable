package com.forgeandfable.domain.download

import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DownloadAttemptRunnerTest {
    private fun item() = LibraryItemEntity(id = 1, title = "Book", author = "Author", mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B, source = ContentSource.TORBOX, sourceId = "torbox:torrent:1", downloadStatus = DownloadStatus.QUEUED)

    @Test fun `failure from a first item attempt schedules retries through exhaustion`() = runTest {
        var stored = item()
        val counts = mutableListOf<Int>()
        suspend fun run() = DownloadAttemptRunner.run(1, { stored }, { stored = it; true }) {
            counts += it.retryCount
            stored = it.copy(downloadStatus = DownloadStatus.FAILED, downloadError = "HTTP 503")
            false // Provider transfer branch has finished, but the item still needs a retry.
        }
        repeat(5) { assertTrue(run()) }
        assertFalse(run())
        assertEquals(listOf(0, 1, 2, 3, 4, 5), counts)
        assertFalse(run())
        assertEquals(6, counts.size)
    }

    @Test fun `permanent failure is not retried and pause or cancel wins during attempt`() = runTest {
        for (status in listOf(DownloadStatus.FAILED, DownloadStatus.PAUSED, DownloadStatus.NONE)) {
            var stored = item()
            assertFalse(DownloadAttemptRunner.run(1, { stored }, { stored = it; true }) {
                stored = it.copy(downloadStatus = status, retryCount = DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS,
                    downloadCancellationRequested = status == DownloadStatus.NONE)
                true
            })
        }
    }

    @Test fun `provider readiness after a retry keeps work scheduled`() = runTest {
        var stored = item().copy(downloadStatus = DownloadStatus.FAILED)
        assertTrue(DownloadAttemptRunner.run(1, { stored }, { stored = it; true }) { true })
        assertEquals(DownloadStatus.WAITING, stored.downloadStatus)
        assertEquals(1, stored.retryCount)
    }

    @Test fun `pause before retry promotion does not resurrect work`() = runTest {
        val stored = item().copy(downloadStatus = DownloadStatus.PAUSED)
        assertFalse(DownloadAttemptRunner.run(1, { stored }, { error("Must not write") }, { error("Must not transfer") }))
    }
}
