package com.forgeandfable.domain.player

import com.forgeandfable.domain.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridStreamPreparePolicyTest {
    private val pendingLocalDownloadStatuses = setOf(
        DownloadStatus.QUEUED,
        DownloadStatus.WAITING,
        DownloadStatus.READY,
        DownloadStatus.DOWNLOADING,
    )

    @Test
    fun `stream prepare must not persist a pending local-download status`() {
        assertFalse(
            pendingLocalDownloadStatuses.contains(
                DebridStreamPreparePolicy.persistedDownloadStatus,
            ),
        )
        assertEquals(DownloadStatus.NONE, DebridStreamPreparePolicy.persistedDownloadStatus)
    }

    @Test
    fun `READY without a local file is cleared when stream starts`() {
        assertTrue(
            DebridStreamPreparePolicy.shouldClearReadyForStream(
                downloadStatus = DownloadStatus.READY,
                localFilePath = null,
            ),
        )
        assertFalse(
            DebridStreamPreparePolicy.shouldClearReadyForStream(
                downloadStatus = DownloadStatus.READY,
                localFilePath = "/data/book.m4b",
            ),
        )
        assertFalse(
            DebridStreamPreparePolicy.shouldClearReadyForStream(
                downloadStatus = DownloadStatus.QUEUED,
                localFilePath = null,
            ),
        )
        assertFalse(
            DebridStreamPreparePolicy.shouldClearReadyForStream(
                downloadStatus = DownloadStatus.NONE,
                localFilePath = null,
            ),
        )
    }

    @Test
    fun streamPreparePersistsTheLibraryRowOnlyAfterFilesAreReady() {
        assertFalse(DebridStreamPreparePolicy.shouldPersistPreparedStream(filesReady = false))
        assertTrue(DebridStreamPreparePolicy.shouldPersistPreparedStream(filesReady = true))
    }

    @Test
    fun aPreparationWithATorrentIdIsRejoinedRatherThanRestarted() {
        val now = 1_700_000_000_000L
        assertTrue(
            DebridStreamPreparePolicy.hasLivePreparation(
                streamPrepareTorrentId = "42",
                streamPrepareStartedAt = now - 10L * 60L * 1000L,
                now = now,
            ),
        )
    }

    @Test
    fun anExpiredPreparationIsStartedFresh() {
        val now = 1_700_000_000_000L
        assertFalse(
            DebridStreamPreparePolicy.hasLivePreparation(
                streamPrepareTorrentId = "42",
                streamPrepareStartedAt = now - DebridStreamPreparePolicy.PREPARATION_EXPIRY_MS - 1L,
                now = now,
            ),
        )
    }

    @Test
    fun halfWrittenPreparationMarkersAreNotRejoined() {
        val now = 1_700_000_000_000L
        assertFalse(
            DebridStreamPreparePolicy.hasLivePreparation(
                streamPrepareTorrentId = null,
                streamPrepareStartedAt = now,
                now = now,
            ),
        )
        assertFalse(
            DebridStreamPreparePolicy.hasLivePreparation(
                streamPrepareTorrentId = "  ",
                streamPrepareStartedAt = now,
                now = now,
            ),
        )
        assertFalse(
            DebridStreamPreparePolicy.hasLivePreparation(
                streamPrepareTorrentId = "42",
                streamPrepareStartedAt = null,
                now = now,
            ),
        )
    }

    @Test
    fun aClockThatMovedBackwardsStillRejoinsRatherThanDiscarding() {
        // The torrent id is the provider own handle and is still valid even if
        // the device clock disagrees about when the wait began.
        val now = 1_700_000_000_000L
        assertTrue(
            DebridStreamPreparePolicy.hasLivePreparation(
                streamPrepareTorrentId = "42",
                streamPrepareStartedAt = now + 60_000L,
                now = now,
            ),
        )
    }
}
