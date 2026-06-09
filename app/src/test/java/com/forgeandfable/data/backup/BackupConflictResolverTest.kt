package com.forgeandfable.data.backup

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupConflictResolverTest {
    @Test
    fun matchesBySourceIdentityBeforeTitleAuthorFallback() {
        val sourceMatch = item(id = 1, title = "Different", sourceId = "source")
        val titleMatch = item(id = 2, title = "Book", sourceId = "other")
        val backup = backup(title = "Book", sourceId = "source")

        assertEquals(sourceMatch, BackupConflictResolver.findMatch(backup, listOf(titleMatch, sourceMatch)))
    }

    @Test
    fun newerProgressWins() {
        assertTrue(BackupConflictResolver.shouldUseBackupProgress(ProgressBackupDto(1, 1, lastUpdatedAt = 20), 10))
        assertFalse(BackupConflictResolver.shouldUseBackupProgress(ProgressBackupDto(1, 1, lastUpdatedAt = 5), 10))
    }

    private fun item(id: Long, title: String, sourceId: String): LibraryItemEntity =
        LibraryItemEntity(
            id = id,
            title = title,
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.LOCAL,
            sourceId = sourceId,
        )

    private fun backup(title: String, sourceId: String): LibraryItemBackupDto =
        LibraryItemBackupDto(
            id = 9,
            title = title,
            author = "Author",
            mediaType = "EBOOK",
            format = "EPUB",
            source = "LOCAL",
            sourceId = sourceId,
        )
}
