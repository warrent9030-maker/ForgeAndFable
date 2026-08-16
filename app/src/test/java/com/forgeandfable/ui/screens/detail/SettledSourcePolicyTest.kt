package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettledSourcePolicyTest {

    @Test
    fun unsavedSearchResultStillNeedsASourceSearch() {
        assertNull(SettledSourcePolicy.reason(item(id = 0L, localFilePath = "/books/alice.m4b")))
    }

    @Test
    fun nullItemNeedsNoDecision() {
        assertNull(SettledSourcePolicy.reason(null))
    }

    @Test
    fun downloadedFileIsSettled() {
        assertEquals(
            SettledSourceReason.LOCAL_COPY,
            SettledSourcePolicy.reason(item(localFilePath = "/books/alice.m4b")),
        )
    }

    @Test
    fun downloadedMultipartAudiobookIsSettled() {
        val parts = DebridAudioParts.encodeLocalPaths(listOf("/books/alice-01.mp3", "/books/alice-02.mp3"))

        assertEquals(
            SettledSourceReason.LOCAL_COPY,
            SettledSourcePolicy.reason(item(localPartPaths = parts)),
        )
    }

    @Test
    fun downloadedStatusWithoutAPathIsSettled() {
        assertEquals(
            SettledSourceReason.LOCAL_COPY,
            SettledSourcePolicy.reason(item(downloadStatus = DownloadStatus.DOWNLOADED)),
        )
    }

    @Test
    fun startedTorBoxStreamIsSettled() {
        assertEquals(
            SettledSourceReason.CHOSEN_STREAM,
            SettledSourcePolicy.reason(
                item(source = ContentSource.TORBOX, torBoxTorrentId = 42, torBoxFileId = 1),
            ),
        )
    }

    @Test
    fun startedRealDebridStreamIsSettled() {
        assertEquals(
            SettledSourceReason.CHOSEN_STREAM,
            SettledSourcePolicy.reason(
                item(source = ContentSource.REAL_DEBRID, realDebridTorrentId = "RD123"),
            ),
        )
    }

    @Test
    fun playedDirectUrlIsSettled() {
        assertEquals(
            SettledSourceReason.CHOSEN_STREAM,
            SettledSourcePolicy.reason(
                item(remoteUrl = "https://example.test/alice.m4b", lastOpenedAt = 1_700_000_000_000L),
            ),
        )
    }

    @Test
    fun neverPlayedDirectUrlStillNeedsASourceSearch() {
        assertNull(SettledSourcePolicy.reason(item(remoteUrl = "https://example.test/alice.m4b")))
    }

    @Test
    fun failedDownloadReopensTheSourceSearch() {
        assertNull(
            SettledSourcePolicy.reason(
                item(
                    source = ContentSource.TORBOX,
                    torBoxTorrentId = 42,
                    downloadStatus = DownloadStatus.FAILED,
                ),
            ),
        )
    }

    @Test
    fun failedDownloadOfAnAlreadyLocalCopyStaysSettled() {
        assertEquals(
            SettledSourceReason.LOCAL_COPY,
            SettledSourcePolicy.reason(
                item(localFilePath = "/books/alice.m4b", downloadStatus = DownloadStatus.FAILED),
            ),
        )
    }

    @Test
    fun bareLibraryRowIsNotSettled() {
        assertFalse(SettledSourcePolicy.isSettled(item()))
    }

    @Test
    fun isSettledAgreesWithReason() {
        assertTrue(SettledSourcePolicy.isSettled(item(localFilePath = "/books/alice.m4b")))
    }

    private fun item(
        id: Long = 7L,
        source: ContentSource = ContentSource.OPEN_LIBRARY,
        localFilePath: String? = null,
        localPartPaths: String? = null,
        downloadStatus: DownloadStatus = DownloadStatus.NONE,
        torBoxTorrentId: Int? = null,
        torBoxFileId: Int? = null,
        realDebridTorrentId: String? = null,
        remoteUrl: String? = null,
        lastOpenedAt: Long? = null,
    ) = LibraryItemEntity(
        id = id,
        title = "Alice's Adventures in Wonderland",
        author = "Lewis Carroll",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = source,
        sourceId = "OL138052W",
        localFilePath = localFilePath,
        localPartPaths = localPartPaths,
        downloadStatus = downloadStatus,
        torBoxTorrentId = torBoxTorrentId,
        torBoxFileId = torBoxFileId,
        realDebridTorrentId = realDebridTorrentId,
        remoteUrl = remoteUrl,
        lastOpenedAt = lastOpenedAt,
    )
}
