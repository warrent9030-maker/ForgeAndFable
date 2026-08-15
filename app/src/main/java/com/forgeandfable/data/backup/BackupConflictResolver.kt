package com.forgeandfable.data.backup

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import java.util.Locale

object BackupConflictResolver {
    fun findMatch(
        backup: LibraryItemBackupDto,
        existing: List<LibraryItemEntity>,
    ): LibraryItemEntity? =
        existing.firstOrNull { item ->
            backup.sourceId.isNotBlank() &&
                item.source.name == backup.source &&
                item.sourceId == backup.sourceId
        } ?: existing.firstOrNull { item ->
            // Restrict the fallback to the same source: title/author can coincide across
            // providers (e.g. a well-known book scraped via TorBox that the user also
            // imported locally), and merging across sources would silently reassign a
            // LOCAL item's provider identity onto a restored TorBox/Real-Debrid row,
            // breaking future local-file lookups for that item.
            item.source.name == backup.source &&
                item.title.normalizedForMatch() == backup.title.normalizedForMatch() &&
                item.author.normalizedForMatch() == backup.author.normalizedForMatch()
        }

    /**
     * Matches by (name, sourceType, sourceUrl) rather than name alone, so two differently
     * configured scrapers that happen to share a display name don't collide on restore and
     * silently overwrite each other's config/credentials-needed state.
     */
    fun findScraperMatch(
        backup: ScraperConfigBackupDto,
        existing: List<ScraperConfigEntity>,
    ): ScraperConfigEntity? =
        existing.firstOrNull { config ->
            config.name == backup.name &&
                config.sourceType.name == backup.sourceType &&
                config.sourceUrl == backup.sourceUrl
        }

    fun shouldUseBackupProgress(
        backup: ProgressBackupDto,
        existingUpdatedAt: Long?,
    ): Boolean = existingUpdatedAt == null || backup.lastUpdatedAt >= existingUpdatedAt

    /** Case/whitespace-insensitive comparison key so formatting drift alone doesn't create duplicates. */
    private fun String.normalizedForMatch(): String =
        trim().lowercase(Locale.ROOT).replace(WHITESPACE_REGEX, " ")

    private val WHITESPACE_REGEX = Regex("\\s+")
}
