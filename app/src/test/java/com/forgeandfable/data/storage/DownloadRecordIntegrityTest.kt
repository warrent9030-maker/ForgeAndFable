package com.forgeandfable.data.storage

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRecordIntegrityTest {
    @Test fun completeRecordIsHealthy() {
        val result = classifyDownloadRecordFiles("book.mp3", emptyList()) { it == "book.mp3" }
        assertEquals(DownloadRecordFileState.COMPLETE, result.state)
        assertEquals(0, result.missingFileCount)
    }

    @Test fun partialMultipartRecordIsRepairable() {
        val result = classifyDownloadRecordFiles(null, listOf("part-1.mp3", "part-2.mp3")) { it == "part-1.mp3" }
        assertEquals(DownloadRecordFileState.PARTIAL, result.state)
        assertEquals(1, result.missingFileCount)
        assertTrue(result.needsRepair)
    }

    @Test fun emptyPathsAreExplicitlyMissing() {
        val result = classifyDownloadRecordFiles("  ", listOf("", "  ")) { true }
        assertEquals(DownloadRecordFileState.EMPTY_PATHS, result.state)
        assertTrue(result.needsRepair)
    }

    @Test fun repairResetsOnlyDownloadMetadata() {
        val item = LibraryItemEntity(
            id = 7,
            title = "Keep me",
            author = "Author",
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.MP3,
            source = ContentSource.LOCAL,
            localFilePath = "/gone/book.mp3",
            localPartPaths = "[\"/gone/part.mp3\"]",
            localPartDurationsMs = "[1000]",
            torBoxAudioParts = DebridAudioParts.encode(listOf(DebridAudioPart(id = 8, displayName = "part", localPath = "/gone/part.mp3"))),
            downloadStatus = DownloadStatus.DOWNLOADED,
            downloadError = "old",
            retryCount = 4,
        )
        val repaired = item.withDownloadMetadataReset()
        assertEquals(item.title, repaired.title)
        assertEquals(item.id, repaired.id)
        assertEquals(item.localFilePath, "/gone/book.mp3")
        assertEquals(null, repaired.localFilePath)
        assertEquals(null, repaired.localPartPaths)
        assertEquals(null, repaired.localPartDurationsMs)
        assertEquals(null, DebridAudioParts.decode(repaired.torBoxAudioParts).single().localPath)
        assertEquals(8, DebridAudioParts.decode(repaired.torBoxAudioParts).single().id)
        assertEquals(DownloadStatus.NONE, repaired.downloadStatus)
        assertEquals(null, repaired.downloadError)
        assertEquals(0, repaired.retryCount)
    }
}
