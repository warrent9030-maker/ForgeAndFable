package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailPrimaryActionPolicyTest {
    @Test
    fun `audiobook without local file shows enabled Play instead of Find Source`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.NONE),
            progress = null,
        )
        assertEquals("Play", state.label)
        assertTrue(state.enabled)
        assertEquals("Play best matching audiobook source", state.contentDescription)
    }

    @Test
    fun `ready audiobook still prefers Play so download stays secondary`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.READY),
            progress = null,
        )
        assertEquals("Play", state.label)
        assertTrue(state.enabled)
    }

    @Test
    fun `stream resolving shows Starting with indeterminate progress`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.NONE),
            progress = null,
            isStreamResolving = true,
        )
        assertEquals("Starting", state.label)
        assertFalse(state.enabled)
        assertTrue(state.indeterminateProgress)
    }

    @Test
    fun `downloading audiobook keeps progress primary action`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.DOWNLOADING),
            progress = 0.4f,
        )
        assertEquals("Downloading\n40%", state.label)
        assertFalse(state.enabled)
        assertEquals(0.4f, state.progress)
    }

    @Test
    fun `paused download shows enabled Resume with last progress`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.PAUSED),
            progress = 0.4f,
        )
        assertEquals("Resume\n40%", state.label)
        assertTrue(state.enabled)
        assertEquals(0.4f, state.progress)
    }

    @Test
    fun `ebook without local file is not forced to Play`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.NONE, mediaType = MediaType.EBOOK, format = MediaFormat.EPUB),
            progress = null,
        )
        assertEquals("Choose Source\nBelow", state.label)
        assertFalse(state.enabled)
    }

    @Test
    fun `audiobook with no sources configured offers Set up a source`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.NONE),
            progress = null,
            noSourcesConfigured = true,
        )
        assertEquals("Set up a source", state.label)
        assertTrue(state.enabled)
        assertTrue(state.opensSources)
        assertFalse(state.resumable)
    }

    @Test
    fun `ebook with no sources configured offers Set up a source`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.NONE, mediaType = MediaType.EBOOK, format = MediaFormat.EPUB),
            progress = null,
            noSourcesConfigured = true,
        )
        assertEquals("Set up a source", state.label)
        assertTrue(state.opensSources)
    }

    @Test
    fun `no sources does not hide an active download`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.DOWNLOADING),
            progress = 0.4f,
            noSourcesConfigured = true,
        )
        assertEquals("Downloading\n40%", state.label)
        assertFalse(state.opensSources)
    }

    @Test
    fun `failed download keeps Retry when no sources are configured`() {
        val state = DetailPrimaryActionPolicy.resolve(
            item(DownloadStatus.FAILED, mediaType = MediaType.EBOOK, format = MediaFormat.EPUB),
            progress = null,
            noSourcesConfigured = true,
        )
        assertEquals("Retry", state.label)
        assertFalse(state.opensSources)
    }

    @Test
    fun `ebook whose download was removed offers Download again`() {
        val removed = item(DownloadStatus.NONE, mediaType = MediaType.EBOOK, format = MediaFormat.EPUB)
            .copy(torBoxTorrentId = 123)

        val state = DetailPrimaryActionPolicy.resolve(removed, progress = null)

        assertEquals("Download", state.label)
        assertEquals("Download again", state.contentDescription)
        assertTrue(state.enabled)
    }

    private fun item(
        status: DownloadStatus,
        mediaType: MediaType = MediaType.AUDIOBOOK,
        format: MediaFormat = MediaFormat.M4B,
    ) = LibraryItemEntity(
        id = 7L,
        title = "Book",
        author = "Author",
        mediaType = mediaType,
        format = format,
        source = ContentSource.AUDIBLE,
        sourceId = "asin",
        downloadStatus = status,
    )
}
