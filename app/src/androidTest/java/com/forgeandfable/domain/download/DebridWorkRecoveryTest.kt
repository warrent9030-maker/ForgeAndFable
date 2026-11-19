package com.forgeandfable.domain.download

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.forgeandfable.ForgeAndFableApp
import com.forgeandfable.MainActivity
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.data.download.DownloadNetworkPolicy
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.EncryptedTokenProvider
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class DebridWorkRecoveryTest {
    private val app = ApplicationProvider.getApplicationContext<ForgeAndFableApp>()
    private val library get() = app.libraryRepository.get()
    private val workManager get() = WorkManager.getInstance(app)
    private val fixtureIds = mutableListOf<Long>()
    private val fixtureFiles = mutableListOf<File>()
    private var recoveryId: UUID? = null

    @After
    fun removeFixtures() = runBlocking(Dispatchers.IO) {
        recoveryId?.let { workManager.cancelWorkById(it).result.get(10, TimeUnit.SECONDS) }
        fixtureIds.forEach { library.delete(it) }
        fixtureFiles.forEach { it.delete() }
    }

    @Test
    fun interruptedDownloadIsRecoveredByTheSameWorkAfterBackoff() = runBlocking(Dispatchers.IO) {
        val network = DownloadNetworkPolicy(app)
        assumeTrue("Use a device with validated Wi-Fi", network.isWifiConnected() && network.hasInternetConnection())
        assumeTrue(
            "Use a test install without a TorBox API key",
            EncryptedTokenProvider(app).getToken().isNullOrBlank(),
        )
        assumeCleanDebridQueue()

        ActivityScenario.launch(MainActivity::class.java).use {
            val oldWork = recoveryWorkIds()
            val interrupted = insertBook(DownloadStatus.DOWNLOADING)
            val partial = downloadFile(".interrupted-${UUID.randomUUID()}.part")
            val completed = downloadFile("completed-${UUID.randomUUID()}.epub")
            val paused = insertBook(DownloadStatus.PAUSED)
            val ready = insertBook(DownloadStatus.READY, MediaType.AUDIOBOOK)
            val cancelled = insertBook(DownloadStatus.QUEUED, cancelled = true)
            val exhausted = insertBook(DownloadStatus.FAILED, retryCount = DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS)

            assertTrue(DebridDownloadLocks.tryAcquire(interrupted))
            try {
                app.recoverInterruptedTransfers()
                val newWork = withTimeout(15_000) {
                    workManager.getWorkInfosForUniqueWorkFlow(DebridDownloadRetryWorker.WORK_NAME).first { entries ->
                        entries.any { it.id !in oldWork }
                    }.single { it.id !in oldWork }
                }
                recoveryId = newWork.id
                val retry = awaitWork(newWork.id, 20_000) {
                    it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount == 1
                }
                assertTrue("A retry must back off", retry.nextScheduleTimeMillis > System.currentTimeMillis())
                assertFalse("Stale partial should be removed on recovery", partial.exists())
                assertTrue("A completed file must survive recovery", completed.exists())
                assertEquals(DownloadStatus.DOWNLOADING, library.getById(interrupted)?.downloadStatus)

                app.recoverInterruptedTransfers()
                assertEquals(setOf(newWork.id), recoveryWorkIds() - oldWork)
            } finally {
                DebridDownloadLocks.release(interrupted)
            }

            val finished = awaitWork(checkNotNull(recoveryId), 60_000) { it.state.isFinished }
            assertEquals(WorkInfo.State.SUCCEEDED, finished.state)
            val recovered = checkNotNull(library.getById(interrupted))
            assertEquals(DownloadStatus.FAILED, recovered.downloadStatus)
            assertFalse("Failure must record a non-blank error", recovered.downloadError.isNullOrBlank())
            assertEquals(DownloadStatus.PAUSED, library.getById(paused)?.downloadStatus)
            assertEquals(DownloadStatus.READY, library.getById(ready)?.downloadStatus)
            assertEquals(DownloadStatus.QUEUED, library.getById(cancelled)?.downloadStatus)
            assertTrue(checkNotNull(library.getById(cancelled)).downloadCancellationRequested)
            assertEquals(DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS, library.getById(exhausted)?.retryCount)
        }
    }

    @Test
    fun pausedAndStreamReadyBooksDoNotScheduleRecovery() = runBlocking(Dispatchers.IO) {
        assumeCleanDebridQueue()
        val oldWork = recoveryWorkIds()
        val paused = insertBook(DownloadStatus.PAUSED)
        val ready = insertBook(DownloadStatus.READY, MediaType.AUDIOBOOK)

        app.recoverInterruptedTransfers()

        assertEquals(oldWork, recoveryWorkIds())
        assertEquals(DownloadStatus.PAUSED, library.getById(paused)?.downloadStatus)
        assertEquals(DownloadStatus.READY, library.getById(ready)?.downloadStatus)
    }

    private suspend fun assumeCleanDebridQueue() {
        assumeTrue(
            "Use a clean test install with no pending or retryable debrid downloads",
            library.getPendingDebridDownloads().isEmpty() &&
                library.getRetryableFailedDownloads(DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS).isEmpty(),
        )
    }

    private suspend fun awaitWork(id: UUID, timeout: Long, matches: (WorkInfo) -> Boolean): WorkInfo =
        withTimeout(timeout) {
            workManager.getWorkInfoByIdFlow(id).first { it != null && matches(it) }!!
        }

    private fun recoveryWorkIds(): Set<UUID> =
        workManager.getWorkInfosForUniqueWork(DebridDownloadRetryWorker.WORK_NAME)
            .get(10, TimeUnit.SECONDS).map { it.id }.toSet()

    private suspend fun insertBook(
        state: DownloadStatus,
        mediaType: MediaType = MediaType.EBOOK,
        cancelled: Boolean = false,
        retryCount: Int = 0,
    ): Long = library.insert(
        LibraryItemEntity(
            title = "Recovery test: $state",
            author = "Test fixture",
            mediaType = mediaType,
            format = if (mediaType == MediaType.EBOOK) MediaFormat.EPUB else MediaFormat.M4B,
            source = ContentSource.TORBOX,
            sourceId = "recovery-test-${UUID.randomUUID()}",
            torBoxTorrentId = 1,
            downloadStatus = state,
            downloadCancellationRequested = cancelled,
            retryCount = retryCount,
        ),
    ).also(fixtureIds::add)

    private fun downloadFile(name: String): File {
        val dir = app.appStorageDownloader.get().managedDownloadsDirectory
        dir.mkdirs()
        return File(dir, name).apply { writeText("test fixture") }.also(fixtureFiles::add)
    }
}
