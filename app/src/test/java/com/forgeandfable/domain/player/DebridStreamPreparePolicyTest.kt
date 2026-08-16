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
}
