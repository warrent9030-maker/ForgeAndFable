package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.DEBRID_STREAM_STILL_PREPARING
import com.forgeandfable.domain.player.DebridStreamPreparePolicy
import com.forgeandfable.domain.player.TORRENT_SOURCE_NEEDS_DOWNLOAD
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDetailDownloadCoordinatorPolicyTest {

    @After
    fun tearDownLocks() {
        DebridDownloadLocks.clear()
    }

    @Test
    fun inFlightStreamPrepareIsNotAutoResumedOrPersisted() {
        val preparing = item(id = 0L, downloadStatus = DownloadStatus.NONE)
        assertFalse(BookDetailDownloadResumePolicy.shouldAttemptAutoResume(preparing, manual = false))
        assertFalse(DebridStreamPreparePolicy.shouldPersistPreparedStream(filesReady = false))
    }

    @Test
    fun autoResumeSkipsAudiobookReady() {
        val item = item(
            id = 12L,
            mediaType = MediaType.AUDIOBOOK,
            downloadStatus = DownloadStatus.READY,
        )
        assertTrue(BookDetailDownloadResumePolicy.shouldSkipAutoResume(item, manual = false))
        assertFalse(BookDetailDownloadResumePolicy.shouldAttemptAutoResume(item, manual = false))
        assertTrue(BookDetailDownloadResumePolicy.shouldResumeDownload(item))
        assertTrue(BookDetailDownloadResumePolicy.shouldAttemptAutoResume(item, manual = true))
    }

    @Test
    fun autoResumePicksUpWaitingAudiobook() {
        val item = item(
            id = 12L,
            mediaType = MediaType.AUDIOBOOK,
            downloadStatus = DownloadStatus.WAITING,
        )
        assertFalse(BookDetailDownloadResumePolicy.shouldSkipAutoResume(item, manual = false))
        assertTrue(BookDetailDownloadResumePolicy.shouldAttemptAutoResume(item, manual = false))
    }

    @Test
    fun autoResumePicksUpReadyEbook() {
        val item = item(
            id = 8L,
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            downloadStatus = DownloadStatus.READY,
        )
        assertFalse(BookDetailDownloadResumePolicy.shouldSkipAutoResume(item, manual = false))
        assertTrue(BookDetailDownloadResumePolicy.shouldAttemptAutoResume(item, manual = false))
    }

    @Test
    fun clearReadyForStreamDropsReadyWithoutLocalFile() {
        val ready = item(id = 4L, downloadStatus = DownloadStatus.READY)
        val cleared = itemClearedForStream(ready)
        assertNotNull(cleared)
        assertEquals(DownloadStatus.NONE, cleared!!.downloadStatus)
        assertNull(cleared.downloadError)

        assertNull(itemClearedForStream(ready.copy(localFilePath = "/data/book.m4b")))
        assertNull(itemClearedForStream(ready.copy(downloadStatus = DownloadStatus.QUEUED)))
    }

    @Test
    fun retryLockMissLeavesExistingWorkAlone() = runTest {
        val itemId = 42L
        assertTrue(DebridDownloadLocks.tryAcquire(itemId))

        var ran = false
        val acquired = runWithDownloadLock(itemId) { ran = true }
        assertFalse(acquired)
        assertFalse(ran)
        assertTrue(DebridDownloadLocks.isLocked(itemId))

        val state = MutableStateFlow(
            BookDetailUiState(sourceActionError = "previous error"),
        )
        state.value = state.value.withDownloadAlreadyRunning()
        assertEquals(DOWNLOAD_ALREADY_RUNNING_MESSAGE, state.value.sourceActionMessage)
        assertNull(state.value.sourceActionError)
    }

    @Test
    fun runWithDownloadLockReleasesAfterBlock() = runTest {
        val itemId = 7L
        val acquired = runWithDownloadLock(itemId) {
            assertTrue(DebridDownloadLocks.isLocked(itemId))
        }
        assertTrue(acquired)
        assertFalse(DebridDownloadLocks.isLocked(itemId))
    }

    @Test
    fun queueTransferSnapshotClearsPendingChoiceAndObservesPersistedId() {
        val source = item(
            id = 0L,
            sourceId = "magnet-1",
            downloadStatus = DownloadStatus.READY,
        ).copy(downloadError = "stale", downloadCancellationRequested = true)
        val queued = queuedTransferCopy(source, persistedId = 99L)
        assertEquals(99L, queued.id)
        assertEquals(DownloadStatus.QUEUED, queued.downloadStatus)
        assertNull(queued.downloadError)
        assertFalse(queued.downloadCancellationRequested)

        val uiState = MutableStateFlow(
            BookDetailUiState(
                item = source.copy(title = "On screen"),
                pendingFiles = listOf(
                    DebridDownloadableFile(
                        provider = DownloadProvider.TORBOX,
                        id = 1,
                        name = "a.m4b",
                        mediaType = MediaType.AUDIOBOOK,
                        format = MediaFormat.M4B,
                    ),
                ),
                pendingLibraryItemId = 3L,
                pendingTorrentId = "12",
                sourceActionError = "old",
            ),
        )
        uiState.value = uiState.value.withQueuedTransfer(queued)
        assertEquals(99L, uiState.value.item?.id)
        assertEquals(DownloadStatus.QUEUED, uiState.value.item?.downloadStatus)
        assertEquals("magnet-1", uiState.value.sourceAddingId)
        assertEquals(DOWNLOAD_QUEUED_MESSAGE, uiState.value.sourceActionMessage)
        assertNull(uiState.value.sourceActionError)
        assertTrue(uiState.value.pendingFiles.isEmpty())
        assertNull(uiState.value.pendingLibraryItemId)
        assertNull(uiState.value.pendingTorrentId)
        assertEquals("On screen", uiState.value.item?.title)
    }

    @Test
    fun observedDownloadMergesProgressWithoutClobberingTitle() {
        val displayed = item(id = 5L, title = "Edited title")
        val stored = displayed.copy(
            title = "Provider title",
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadProgress = 0.4f,
            downloadError = null,
        )
        val next = applyObservedDownload(BookDetailUiState(item = displayed), stored)
        assertEquals("Edited title", next.item?.title)
        assertEquals(DownloadStatus.DOWNLOADING, next.item?.downloadStatus)
        assertEquals(0.4f, next.downloadProgress)
        assertTrue(downloadObservationUnchanged(stored, stored.copy(title = "ignored")))
        assertFalse(
            downloadObservationUnchanged(
                stored,
                stored.copy(downloadProgress = 0.5f),
            ),
        )
        val empty = BookDetailUiState()
        assertSame(empty, applyObservedDownload(empty, stored))
    }

    @Test
    fun failedDownloadRetainsRetryBudgetAndClearsStaleQueuedMessage() {
        val displayed = item(id = 5L)
        val stored = displayed.copy(downloadStatus = DownloadStatus.FAILED, retryCount = 5)
        val next = applyObservedDownload(BookDetailUiState(item = displayed, sourceAddingId = stored.sourceId,
            sourceActionMessage = DOWNLOAD_QUEUED_MESSAGE), stored)
        assertEquals(5, next.item?.retryCount)
        assertNull(next.sourceAddingId)
        assertNull(next.sourceActionMessage)
        assertFalse(downloadObservationUnchanged(stored, stored.copy(retryCount = 4)))
    }

    @Test
    fun providerErrorsRedactBearerAndQueryCredentials() {
        val redacted = providerActionError(
            IllegalStateException("Bearer SYNTHETIC_BEARER https://cdn.example/file?token=SYNTHETIC_TOKEN"),
            "Failed to queue torrent on TorBox",
        )
        assertFalse(redacted.contains("SYNTHETIC_BEARER"))
        assertFalse(redacted.contains("SYNTHETIC_TOKEN"))
        assertTrue(redacted.contains("[REDACTED]"))

        assertEquals(
            "Failed to add magnet to Real-Debrid",
            providerActionError(null, "Failed to add magnet to Real-Debrid"),
        )
    }

    @Test
    fun debridStreamFailureUsesGenericPreparingWhenAProviderIsEnabled() {
        assertEquals(
            TORRENT_SOURCE_NEEDS_DOWNLOAD,
            debridStreamFailureMessage(torBoxEnabled = false, realDebridEnabled = false),
        )
        assertEquals(
            DEBRID_STREAM_STILL_PREPARING,
            debridStreamFailureMessage(torBoxEnabled = true, realDebridEnabled = false),
        )
        assertEquals(
            DEBRID_STREAM_STILL_PREPARING,
            debridStreamFailureMessage(torBoxEnabled = false, realDebridEnabled = true),
        )
    }

    private fun item(
        id: Long = 1L,
        title: String = "Book",
        mediaType: MediaType = MediaType.AUDIOBOOK,
        format: MediaFormat = MediaFormat.M4B,
        downloadStatus: DownloadStatus = DownloadStatus.NONE,
        sourceId: String = "magnet-book",
    ) = LibraryItemEntity(
        id = id,
        title = title,
        author = "Author",
        mediaType = mediaType,
        format = format,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = sourceId,
        remoteUrl = "magnet:?xt=urn:btih:abc123",
        downloadStatus = downloadStatus,
    )
}
