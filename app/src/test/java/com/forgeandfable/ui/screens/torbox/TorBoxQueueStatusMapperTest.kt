package com.forgeandfable.ui.screens.torbox

import com.forgeandfable.data.remote.model.TorBoxFile
import com.forgeandfable.data.remote.model.TorBoxQueuedTorrent
import com.forgeandfable.data.remote.model.TorBoxTorrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TorBoxQueueStatusMapperTest {

    @Test
    fun queuedTorrentMapsToSubmittedQueued() {
        val item = TorBoxQueueStatusMapper.mapQueued(
            TorBoxQueuedTorrent(id = 1, name = "Book", status = "queued"),
        )

        assertEquals(TorBoxLifecycleState.SUBMITTED_QUEUED, item.lifecycleState)
    }

    @Test
    fun queuedDownloadingStatusMapsToProcessing() {
        val item = TorBoxQueueStatusMapper.mapQueued(
            TorBoxQueuedTorrent(id = 1, name = "Book", status = "downloading"),
        )

        assertEquals(TorBoxLifecycleState.PROCESSING_DOWNLOADING, item.lifecycleState)
    }

    @Test
    fun readyDownloadMapsToCachedReady() {
        val item = TorBoxQueueStatusMapper.mapDownload(
            TorBoxTorrent(
                id = 2,
                name = "Ready Book",
                downloadPresent = true,
                files = listOf(TorBoxFile(id = 10, name = "Ready Book.m4b")),
            ),
        )

        assertEquals(TorBoxLifecycleState.CACHED_READY, item.lifecycleState)
    }

    @Test
    fun cachedStatusMapsToCachedReady() {
        val item = TorBoxQueueStatusMapper.mapDownload(
            TorBoxTorrent(id = 2, name = "Cached Book", status = "cached"),
        )

        assertEquals(TorBoxLifecycleState.CACHED_READY, item.lifecycleState)
    }

    @Test
    fun completedStatusMapsToCompletedBeforeReady() {
        val item = TorBoxQueueStatusMapper.mapDownload(
            TorBoxTorrent(
                id = 2,
                name = "Finished Book",
                status = "completed",
                downloadPresent = true,
            ),
        )

        assertEquals(TorBoxLifecycleState.COMPLETED, item.lifecycleState)
    }

    @Test
    fun failedStatusMapsToFailedBeforeCompleted() {
        val item = TorBoxQueueStatusMapper.mapDownload(
            TorBoxTorrent(
                id = 2,
                name = "Broken Book",
                status = "completed with error",
                downloadPresent = true,
            ),
        )

        assertEquals(TorBoxLifecycleState.FAILED_ERROR, item.lifecycleState)
    }

    @Test
    fun queueItemIsDedupedWhenDownloadHasSameHash() {
        val items = TorBoxQueueStatusMapper.map(
            downloads = listOf(TorBoxTorrent(id = 99, name = "Book", hash = "ABC", status = "downloading")),
            queued = listOf(TorBoxQueuedTorrent(id = 1, name = "Book", hash = "abc", status = "queued")),
        )

        assertEquals(1, items.size)
        assertFalse(items.any { it.lifecycleState == TorBoxLifecycleState.SUBMITTED_QUEUED })
    }
}
