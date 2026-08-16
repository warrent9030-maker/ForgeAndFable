package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryHomeModelsTest {
    @Test fun filterSeparatesFinishedAndInProgress() {
        val inProgress = entry(1, progress = 0.4)
        val finished = entry(2, progress = 1.0, completed = true)
        assertEquals(listOf(inProgress), listOf(inProgress, finished).filterForLibrary(LibraryFinishedFilter.IN_PROGRESS))
        assertEquals(listOf(finished), listOf(inProgress, finished).filterForLibrary(LibraryFinishedFilter.FINISHED))
    }

    @Test fun invalidPersistedFilterRecoversToAll() {
        assertEquals(LibraryFinishedFilter.ALL, LibraryFinishedFilter.fromPersisted("unexpected"))
        assertEquals(LibraryFinishedFilter.ALL, LibraryFinishedFilter.fromPersisted(null))
    }

    @Test fun overviewSectionsUseRealItemState() {
        val added = entry(1, addedAt = 10)
        val played = entry(2, lastOpenedAt = 20)
        val downloading = entry(3, status = DownloadStatus.DOWNLOADING)
        val paused = entry(4, status = DownloadStatus.PAUSED, addedAt = 40)
        assertEquals(1, listOf(added, played, downloading).recentlyAdded().first().item.id)
        assertEquals(2, listOf(added, played, downloading).recentlyPlayed().single().item.id)
        assertEquals(3, listOf(added, played, downloading).activeDownloads().single().item.id)
        assertEquals(listOf(4L, 3L), listOf(added, downloading, paused).activeDownloads().map { it.item.id })
    }

    private fun entry(id: Long, progress: Double? = null, completed: Boolean = false, addedAt: Long = id, lastOpenedAt: Long? = null, status: DownloadStatus = DownloadStatus.NONE) =
        LibraryWithProgress(
            LibraryItemEntity(id = id, title = "Book $id", author = "Author", mediaType = MediaType.EBOOK, format = MediaFormat.EPUB, source = ContentSource.LOCAL, addedAt = addedAt, lastOpenedAt = lastOpenedAt, downloadStatus = status),
            progress?.let { ProgressEntity(libraryItemId = id, progress = it, isCompleted = completed) },
        )
}
