package com.forgeandfable.data.backup

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun titleAuthorFallbackToleratesWhitespaceAndCaseDrift() {
        val existingItem = item(id = 1, title = "  The   Book ", sourceId = "other")
        val backup = backup(title = "the book", sourceId = "")

        assertEquals(existingItem, BackupConflictResolver.findMatch(backup, listOf(existingItem)))
    }

    @Test
    fun titleAuthorFallbackNeverMatchesAcrossDifferentSources() {
        // Same title/author, but the existing row is a LOCAL import and the backup item is a
        // TorBox item with no sourceId to match on. These must never merge: doing so would
        // reassign the LOCAL item's provider identity and orphan its file lookup.
        val localItem = item(id = 1, title = "Dracula", sourceId = "", source = ContentSource.LOCAL)
        val torBoxBackup = backup(title = "Dracula", sourceId = "", source = "TORBOX")

        assertNull(BackupConflictResolver.findMatch(torBoxBackup, listOf(localItem)))
    }

    @Test
    fun newerProgressWins() {
        assertTrue(BackupConflictResolver.shouldUseBackupProgress(ProgressBackupDto(1, 1, lastUpdatedAt = 20), 10))
        assertFalse(BackupConflictResolver.shouldUseBackupProgress(ProgressBackupDto(1, 1, lastUpdatedAt = 5), 10))
    }

    @Test
    fun scraperMatchRequiresNameSourceTypeAndUrlTogether() {
        val existingConfig = scraperConfig(id = 1, name = "MyAPI", sourceUrl = "https://a.example.com")
        val sameNameDifferentUrl = scraperBackup(name = "MyAPI", sourceUrl = "https://b.example.com")
        val exactMatch = scraperBackup(name = "MyAPI", sourceUrl = "https://a.example.com")

        assertNull(BackupConflictResolver.findScraperMatch(sameNameDifferentUrl, listOf(existingConfig)))
        assertEquals(existingConfig, BackupConflictResolver.findScraperMatch(exactMatch, listOf(existingConfig)))
    }

    private fun item(
        id: Long,
        title: String,
        sourceId: String,
        source: ContentSource = ContentSource.LOCAL,
    ): LibraryItemEntity =
        LibraryItemEntity(
            id = id,
            title = title,
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = source,
            sourceId = sourceId,
        )

    private fun backup(title: String, sourceId: String, source: String = "LOCAL"): LibraryItemBackupDto =
        LibraryItemBackupDto(
            id = 9,
            title = title,
            author = "Author",
            mediaType = "EBOOK",
            format = "EPUB",
            source = source,
            sourceId = sourceId,
        )

    private fun scraperConfig(id: Long, name: String, sourceUrl: String?): ScraperConfigEntity =
        ScraperConfigEntity(
            id = id,
            name = name,
            configJson = "{}",
            sourceType = ScraperSourceType.URL,
            sourceUrl = sourceUrl,
            status = ScraperStatus.ACTIVE,
        )

    private fun scraperBackup(name: String, sourceUrl: String?): ScraperConfigBackupDto =
        ScraperConfigBackupDto(
            id = 1,
            name = name,
            configJson = "{}",
            sourceType = "URL",
            sourceUrl = sourceUrl,
            status = "ACTIVE",
        )
}
