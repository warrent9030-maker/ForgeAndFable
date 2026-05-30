package com.forgeandfable.ui.screens.torbox

import com.forgeandfable.data.remote.model.TorBoxFile
import com.forgeandfable.data.remote.model.TorBoxQueuedTorrent
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.data.repository.TorBoxQueuedRemoteItem
import com.forgeandfable.data.repository.TorBoxRemoteItem
import com.forgeandfable.data.repository.TorBoxSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TorBoxQueueStatusMapperTest {

    @Test
    fun queuedTorrentMapsToSubmittedQueued() {
        val item = TorBoxQueueStatusMapper.mapQueued(
            TorBoxQueuedTorrent(id = 1, name = "Book", status = "queued"),
        )

        assertEquals(TorBoxSourceType.TORRENT, item.sourceType)
        assertEquals(TorBoxLifecycleState.SUBMITTED_QUEUED, item.lifecycleState)
    }

    @Test
    fun queuedDownloadingStatusMapsToProcessing() {
        val item = TorBoxQueueStatusMapper.mapQueued(
            TorBoxQueuedTorrent(id = 1, name = "Book", status = "downloading"),
            TorBoxSourceType.USENET,
        )

        assertEquals(TorBoxSourceType.USENET, item.sourceType)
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
            TorBoxSourceType.WEBDL,
        )

        assertEquals(TorBoxSourceType.WEBDL, item.sourceType)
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
        val items = TorBoxQueueStatusMapper.mapRemote(
            downloads = listOf(
                TorBoxRemoteItem(
                    TorBoxSourceType.TORRENT,
                    TorBoxTorrent(id = 99, name = "Book", hash = "ABC", status = "downloading"),
                ),
            ),
            queued = listOf(
                TorBoxQueuedRemoteItem(
                    TorBoxSourceType.TORRENT,
                    TorBoxQueuedTorrent(id = 1, name = "Book", hash = "abc", status = "queued"),
                ),
            ),
        )

        assertEquals(1, items.size)
        assertFalse(items.any { it.lifecycleState == TorBoxLifecycleState.SUBMITTED_QUEUED })
    }

    @Test
    fun queuedTorrentUsenetAndWebDlAllAppearWithSourceTypes() {
        val items = TorBoxQueueStatusMapper.mapRemote(
            downloads = emptyList(),
            queued = listOf(
                TorBoxQueuedRemoteItem(
                    TorBoxSourceType.TORRENT,
                    TorBoxQueuedTorrent(id = 1, name = "Torrent Book", status = "queued"),
                ),
                TorBoxQueuedRemoteItem(
                    TorBoxSourceType.USENET,
                    TorBoxQueuedTorrent(id = 2, name = "Usenet Book", status = "queued"),
                ),
                TorBoxQueuedRemoteItem(
                    TorBoxSourceType.WEBDL,
                    TorBoxQueuedTorrent(id = 3, name = "WebDL Book", status = "queued"),
                ),
            ),
        )

        assertEquals(
            listOf(TorBoxSourceType.TORRENT, TorBoxSourceType.USENET, TorBoxSourceType.WEBDL),
            items.map { it.sourceType },
        )
    }

    @Test
    fun queuedTorrentDoesNotDedupeUsenetDownloadWithSameHash() {
        val items = TorBoxQueueStatusMapper.mapRemote(
            downloads = listOf(
                TorBoxRemoteItem(
                    TorBoxSourceType.USENET,
                    TorBoxTorrent(id = 99, name = "Usenet Book", hash = "abc", status = "downloading"),
                ),
            ),
            queued = listOf(
                TorBoxQueuedRemoteItem(
                    TorBoxSourceType.TORRENT,
                    TorBoxQueuedTorrent(id = 1, name = "Torrent Book", hash = "ABC", status = "queued"),
                ),
            ),
        )

        assertEquals(2, items.size)
        assertEquals(
            setOf(TorBoxSourceType.TORRENT, TorBoxSourceType.USENET),
            items.map { it.sourceType }.toSet(),
        )
    }

    @Test
    fun lifecycleCountsIncludeAllSourceTypes() {
        val items = TorBoxQueueStatusMapper.mapRemote(
            downloads = listOf(
                TorBoxRemoteItem(
                    TorBoxSourceType.TORRENT,
                    TorBoxTorrent(id = 1, name = "Ready", downloadPresent = true),
                ),
                TorBoxRemoteItem(
                    TorBoxSourceType.USENET,
                    TorBoxTorrent(id = 2, name = "Failed", status = "failed"),
                ),
            ),
            queued = listOf(
                TorBoxQueuedRemoteItem(
                    TorBoxSourceType.WEBDL,
                    TorBoxQueuedTorrent(id = 3, name = "Queued", status = "queued"),
                ),
            ),
        )

        assertEquals(1, items.count { it.lifecycleState == TorBoxLifecycleState.CACHED_READY })
        assertEquals(1, items.count { it.lifecycleState == TorBoxLifecycleState.FAILED_ERROR })
        assertEquals(1, items.count { it.lifecycleState == TorBoxLifecycleState.SUBMITTED_QUEUED })
    }

    @Test
    fun sourceLabelsUseQueueCopy() {
        assertEquals("Torrent", TorBoxSourceType.TORRENT.queueSourceLabel())
        assertEquals("Usenet", TorBoxSourceType.USENET.queueSourceLabel())
        assertEquals("WebDL", TorBoxSourceType.WEBDL.queueSourceLabel())
    }
}
