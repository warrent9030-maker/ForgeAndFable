package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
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
}
