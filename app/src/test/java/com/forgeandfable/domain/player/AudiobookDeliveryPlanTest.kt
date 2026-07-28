package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookDeliveryPlan.DownloadRequired
import com.forgeandfable.domain.player.AudiobookDeliveryPlan.PlayLocal
import com.forgeandfable.domain.player.AudiobookDeliveryPlan.Stream
import com.forgeandfable.domain.player.AudiobookDeliveryPlan.Unavailable
import com.forgeandfable.domain.player.AudiobookDeliveryPreference.DOWNLOAD_FIRST
import com.forgeandfable.domain.player.AudiobookDeliveryPreference.STREAM_FIRST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AudiobookDeliveryPlanTest {
    @Test
    fun `stream first plans remote playback when durable remote identity exists`() {
        val source = audiobook(remoteUrl = "https://example.test/book.m4b")

        assertEquals(Stream(source), AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, noneExist))
    }

    @Test
    fun `stream first falls back to valid local media without remote identity`() {
        val source = audiobook(localFilePath = "/books/book.m4b")

        assertEquals(
            PlayLocal(listOf("/books/book.m4b"), emptyList()),
            AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, only("/books/book.m4b")),
        )
    }

    @Test
    fun `download first plays valid local media`() {
        val source = audiobook(localFilePath = "/books/book.m4b")

        assertEquals(
            PlayLocal(listOf("/books/book.m4b"), emptyList()),
            AudiobookDeliveryPlanner.plan(source, DOWNLOAD_FIRST, only("/books/book.m4b")),
        )
    }

    @Test
    fun `download first without valid local media requires download`() {
        val source = audiobook(remoteUrl = "https://example.test/book.m4b", localFilePath = "/missing.m4b")

        assertEquals(DownloadRequired(source), AudiobookDeliveryPlanner.plan(source, DOWNLOAD_FIRST, noneExist))
    }

    @Test
    fun `stream failure never becomes download required`() {
        val source = audiobook(localFilePath = "/missing.m4b")

        assertSame(Unavailable, AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, noneExist))
    }

    @Test
    fun `multipart local urls retain order and aligned durations`() {
        val paths = listOf("/books/part-1.mp3", "/books/part-2.mp3", "/books/part-10.mp3")
        val durations = listOf(10_000L, 20_000L, 30_000L)
        val source = audiobook(
            localPartPaths = DebridAudioParts.encodeLocalPaths(paths),
            localPartDurationsMs = DebridAudioParts.encodeLocalDurations(durations),
        )

        assertEquals(
            PlayLocal(paths, durations),
            AudiobookDeliveryPlanner.plan(source, DOWNLOAD_FIRST, paths::contains),
        )
    }

    @Test
    fun `provider identity is durable remote identity`() {
        val torBox = audiobook(torBoxTorrentId = 12, torBoxFileId = 34)
        val realDebrid = audiobook(
            realDebridTorrentId = "torrent-id",
            realDebridFileId = 56,
        )

        assertEquals(Stream(torBox), AudiobookDeliveryPlanner.plan(torBox, STREAM_FIRST, noneExist))
        assertEquals(Stream(realDebrid), AudiobookDeliveryPlanner.plan(realDebrid, STREAM_FIRST, noneExist))
    }

    private fun audiobook(
        remoteUrl: String? = null,
        localFilePath: String? = null,
        localPartPaths: String? = null,
        localPartDurationsMs: String? = null,
        torBoxTorrentId: Int? = null,
        torBoxFileId: Int? = null,
        realDebridTorrentId: String? = null,
        realDebridFileId: Int? = null,
    ) = LibraryItemEntity(
        title = "Book",
        author = "Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.TORBOX,
        durationMs = 60_000L,
        remoteUrl = remoteUrl,
        localFilePath = localFilePath,
        localPartPaths = localPartPaths,
        localPartDurationsMs = localPartDurationsMs,
        torBoxTorrentId = torBoxTorrentId,
        torBoxFileId = torBoxFileId,
        realDebridTorrentId = realDebridTorrentId,
        realDebridFileId = realDebridFileId,
    )

    private fun only(path: String): (String) -> Boolean = { it == path }

    private companion object {
        val noneExist: (String) -> Boolean = { false }
    }
}
