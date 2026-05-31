package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSourcePolicyTest {

    @Test
    fun directHttpUrlIsNotDownloadable() {
        assertFalse(DownloadSourcePolicy.canStartTorBoxDownload("https://example.com/book.epub"))
    }

    @Test
    fun magnetUrlIsDownloadableThroughTorBox() {
        assertTrue(DownloadSourcePolicy.canStartTorBoxDownload("magnet:?xt=urn:btih:abc123&dn=Book"))
    }

    @Test
    fun knownTorBoxItemCanResumeEvenWithResolvedFileUrl() {
        val item = LibraryItemEntity(
            title = "Book",
            author = "Author",
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.CUSTOM_SCRAPER,
            remoteUrl = "https://storage.torbox.app/file.m4b",
            torBoxTorrentId = 123,
        )

        assertTrue(DownloadSourcePolicy.canStartTorBoxDownload(item))
    }

    @Test
    fun torBoxSourceWithDirectUrlCanDownload() {
        val item = LibraryItemEntity(
            title = "Book.epub",
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.TORBOX,
            remoteUrl = "https://storage.torbox.app/file.epub",
            torBoxTorrentId = 123,
            torBoxFileId = 456,
        )

        assertTrue(DownloadSourcePolicy.canDirectDownloadTorBoxSource(item))
        assertTrue(DownloadSourcePolicy.canStartTorBoxDownload(item))
    }

    @Test
    fun torBoxSourceWithDirectUrlCanDownloadWithoutIds() {
        val item = LibraryItemEntity(
            title = "Book.pdf",
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.PDF,
            source = ContentSource.TORBOX,
            remoteUrl = "https://storage.torbox.app/file.pdf",
        )

        assertTrue(DownloadSourcePolicy.canDirectDownloadTorBoxSource(item))
        assertTrue(DownloadSourcePolicy.canStartTorBoxDownload(item))
    }

    @Test
    fun torBoxBestSearchStyleDirectUrlShowsDownloadAction() {
        val item = LibraryItemEntity(
            title = "Book.m4b",
            author = "Author",
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.CUSTOM_SCRAPER,
            sourceId = "torbox-result-1",
            remoteUrl = "https://storage.torbox.app/file.m4b",
        )

        assertTrue(DownloadSourcePolicy.canDirectDownloadTorBoxSource(item))
        assertTrue(DownloadSourcePolicy.canStartTorBoxDownload(item))
        assertEquals("Download", DownloadSourcePolicy.actionLabel(item, isAdding = false))
    }

    @Test
    fun torBoxUsenetSourceCanRequestDownloadWithoutStoredUrl() {
        val item = LibraryItemEntity(
            title = "Book.m4b",
            author = "Author",
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.TORBOX,
            sourceId = "torbox:usenet:42:10",
            torBoxTorrentId = 42,
            torBoxFileId = 10,
        )

        assertTrue(DownloadSourcePolicy.canDirectDownloadTorBoxSource(item))
        assertTrue(DownloadSourcePolicy.canStartTorBoxDownload(item))
    }

    @Test
    fun externalDirectHttpUrlRemainsUnsupported() {
        val item = LibraryItemEntity(
            title = "Book",
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.CUSTOM_SCRAPER,
            remoteUrl = "https://example.com/book.epub",
        )

        assertFalse(DownloadSourcePolicy.canDirectDownloadTorBoxSource(item))
        assertFalse(DownloadSourcePolicy.canStartTorBoxDownload(item))
        assertEquals("TorBox only", DownloadSourcePolicy.actionLabel(item, isAdding = false))
    }

    @Test
    fun externalDirectHttpUrlCanDownloadWithRealDebridEnabled() {
        val item = LibraryItemEntity(
            title = "Book",
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.CUSTOM_SCRAPER,
            remoteUrl = "https://example.com/book.epub",
        )

        assertTrue(
            DownloadSourcePolicy.canStartDownload(
                item = item,
                torBoxEnabled = false,
                realDebridEnabled = true,
            ),
        )
        assertEquals(
            "Add to Real-Debrid",
            DownloadSourcePolicy.actionLabel(
                item = item,
                isAdding = false,
                torBoxEnabled = false,
                realDebridEnabled = true,
            ),
        )
    }

    @Test
    fun realDebridSourceCanDownloadEvenWhenTorBoxIsDisabled() {
        val item = LibraryItemEntity(
            title = "Book",
            author = "Author",
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.REAL_DEBRID,
            remoteUrl = "https://real-debrid.com/d/file",
        )

        assertTrue(
            DownloadSourcePolicy.canStartDownload(
                item = item,
                torBoxEnabled = false,
                realDebridEnabled = true,
            ),
        )
        assertEquals(
            "Download",
            DownloadSourcePolicy.actionLabel(
                item = item,
                isAdding = false,
                torBoxEnabled = false,
                realDebridEnabled = true,
            ),
        )
    }

    @Test
    fun torBoxMagnetStillUsesTorBoxQueuePath() {
        val item = LibraryItemEntity(
            title = "Book",
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.TORBOX,
            remoteUrl = "magnet:?xt=urn:btih:abc123&dn=Book",
        )

        assertFalse(DownloadSourcePolicy.canDirectDownloadTorBoxSource(item))
        assertTrue(DownloadSourcePolicy.canStartTorBoxDownload(item))
        assertEquals("Add to TorBox", DownloadSourcePolicy.actionLabel(item, isAdding = false))
    }
}
