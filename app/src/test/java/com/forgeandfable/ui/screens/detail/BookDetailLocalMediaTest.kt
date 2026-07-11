package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookDetailLocalMediaTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun metadataOnlyEpubCannotOpenReader() {
        assertFalse(item(localFilePath = null).canOpenLocalMedia())
    }

    @Test
    fun downloadedStatusWithoutAFileCannotOpenReader() {
        assertFalse(
            item(
                localFilePath = "/missing/Through_the_Looking_Glass.epub",
                downloadStatus = DownloadStatus.DOWNLOADED,
            ).canOpenLocalMedia(),
        )
    }

    @Test
    fun existingLocalEpubCanOpenReader() {
        val epub = temporaryFolder.newFile("book.epub")

        assertTrue(item(localFilePath = epub.absolutePath).canOpenLocalMedia())
    }

    private fun item(
        localFilePath: String?,
        downloadStatus: DownloadStatus = DownloadStatus.NONE,
    ) = LibraryItemEntity(
        title = "Through the Looking-Glass",
        author = "Lewis Carroll",
        mediaType = MediaType.EBOOK,
        format = MediaFormat.EPUB,
        source = ContentSource.OPEN_LIBRARY,
        sourceId = "OL151406W",
        localFilePath = localFilePath,
        downloadStatus = downloadStatus,
    )
}
