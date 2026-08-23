package com.forgeandfable.domain.player

import com.forgeandfable.domain.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridStreamPreparePolicyTest {

    @Test
    fun preparationNeverLooksLikeAPendingDeviceDownload() {
        // The whole reason stream preparation keeps its own columns: writing
        // QUEUED/WAITING/READY here would make the download worker and detail
        // auto-resume start downloading an audiobook the user only meant to stream.
        assertEquals(DownloadStatus.NONE, DebridStreamPreparePolicy.persistedDownloadStatus)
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
        // The torrent id is the provider's own handle and is still valid even
        // if the device clock disagrees about when the wait began.
        val now = 1_700_000_000_000L
        assertTrue(
            DebridStreamPreparePolicy.hasLivePreparation(
                streamPrepareTorrentId = "42",
                streamPrepareStartedAt = now + 60_000L,
                now = now,
            ),
        )
    }

    @Test
    fun readyStatusIsClearedBeforeStreamingSoAutoResumeDoesNotHijackIt() {
        assertTrue(
            DebridStreamPreparePolicy.shouldClearReadyForStream(
                downloadStatus = DownloadStatus.READY,
                localFilePath = null,
            ),
        )
        // An item with a real local file is genuinely downloaded; leave it be.
        assertFalse(
            DebridStreamPreparePolicy.shouldClearReadyForStream(
                downloadStatus = DownloadStatus.READY,
                localFilePath = "/data/books/dune.m4b",
            ),
        )
    }
}
