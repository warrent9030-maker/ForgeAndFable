package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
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
    fun `stream first plans remote playback when validated remote capability exists`() {
        val source = audiobook()

        assertEquals(
            Stream(source),
            AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, null, AudiobookRemoteStreamCapability.Available),
        )
    }

    @Test
    fun `stream first plays valid local media even when remote capability exists`() {
        val source = audiobook()
        val local = AudiobookLocalMedia(listOf("/books/book.m4b"), emptyList())

        assertEquals(
            PlayLocal(local.urls, local.partDurationsMs),
            AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, local, AudiobookRemoteStreamCapability.Available),
        )
    }

    @Test
    fun `stream first falls back to valid local media without remote capability`() {
        val source = audiobook()
        val local = AudiobookLocalMedia(listOf("/books/book.m4b"), emptyList())

        assertEquals(
            PlayLocal(local.urls, local.partDurationsMs),
            AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, local, unavailableRemote),
        )
    }

    @Test
    fun `download first plays valid local media`() {
        val source = audiobook()
        val local = AudiobookLocalMedia(listOf("/books/book.m4b"), emptyList())

        assertEquals(
            PlayLocal(local.urls, local.partDurationsMs),
            AudiobookDeliveryPlanner.plan(source, DOWNLOAD_FIRST, local, unavailableRemote),
        )
    }

    @Test
    fun `download first without valid local media requires download`() {
        val source = audiobook()

        assertEquals(
            DownloadRequired(source),
            AudiobookDeliveryPlanner.plan(source, DOWNLOAD_FIRST, null, unavailableRemote),
        )
    }

    @Test
    fun `stream failure never becomes download required`() {
        val source = audiobook()

        assertSame(
            Unavailable,
            AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, null, unavailableRemote),
        )
    }

    @Test
    fun `empty local urls cannot produce local playback`() {
        val source = audiobook()
        val local = AudiobookLocalMedia(emptyList(), emptyList())

        assertSame(
            Unavailable,
            AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, local, unavailableRemote),
        )
        assertEquals(
            DownloadRequired(source),
            AudiobookDeliveryPlanner.plan(source, DOWNLOAD_FIRST, local, unavailableRemote),
        )
    }

    @Test
    fun `blank local urls cannot produce local playback`() {
        val local = AudiobookLocalMedia(listOf("  ", ""), listOf(10_000L, 20_000L))

        assertSame(
            Unavailable,
            AudiobookDeliveryPlanner.plan(audiobook(), STREAM_FIRST, local, unavailableRemote),
        )
        assertEquals(
            DownloadRequired(audiobook()),
            AudiobookDeliveryPlanner.plan(audiobook(), DOWNLOAD_FIRST, local, unavailableRemote),
        )
    }

    @Test
    fun `mismatched multipart durations cannot produce local playback`() {
        val local = AudiobookLocalMedia(
            urls = listOf("/books/part-1.mp3", "/books/part-2.mp3"),
            partDurationsMs = listOf(10_000L),
        )

        assertSame(
            Unavailable,
            AudiobookDeliveryPlanner.plan(audiobook(), STREAM_FIRST, local, unavailableRemote),
        )
        assertEquals(
            DownloadRequired(audiobook()),
            AudiobookDeliveryPlanner.plan(audiobook(), DOWNLOAD_FIRST, local, unavailableRemote),
        )
    }

    @Test
    fun `adapter supplied multipart local urls retain order and aligned durations`() {
        val local = AudiobookLocalMedia(
            urls = listOf("/books/part-1.mp3", "/books/part-2.mp3", "/books/part-10.mp3"),
            partDurationsMs = listOf(10_000L, 20_000L, 30_000L),
        )

        assertEquals(
            PlayLocal(local.urls, local.partDurationsMs),
            AudiobookDeliveryPlanner.plan(audiobook(), DOWNLOAD_FIRST, local, unavailableRemote),
        )
    }

    @Test
    fun `adapter supplied downloaded multipart media is playable without provider metadata`() {
        val local = AudiobookLocalMedia(
            urls = listOf("/downloaded/one.mp3", "/downloaded/two.mp3"),
            partDurationsMs = listOf(12_000L, 18_000L),
        )

        assertEquals(
            PlayLocal(local.urls, local.partDurationsMs),
            AudiobookDeliveryPlanner.plan(audiobook(), DOWNLOAD_FIRST, local, unavailableRemote),
        )
    }

    @Test
    fun `raw provider metadata cannot create stream capability`() {
        val source = audiobook()

        assertSame(
            Unavailable,
            AudiobookDeliveryPlanner.plan(source, STREAM_FIRST, null, unavailableRemote),
        )
    }

    private fun audiobook() = LibraryItemEntity(
        title = "Book",
        author = "Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.TORBOX,
    )

    private companion object {
        val unavailableRemote = AudiobookRemoteStreamCapability.Unavailable
    }
}
