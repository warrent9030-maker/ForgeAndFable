package com.forgeandfable.data.backup

import com.forgeandfable.data.local.entity.LibraryItemEntity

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
            item.title.equals(backup.title, ignoreCase = true) &&
                item.author.equals(backup.author, ignoreCase = true)
        }

    fun shouldUseBackupProgress(
        backup: ProgressBackupDto,
        existingUpdatedAt: Long?,
    ): Boolean = existingUpdatedAt == null || backup.lastUpdatedAt >= existingUpdatedAt
}
