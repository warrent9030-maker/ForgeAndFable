package com.forgeandfable.data.backup

object BackupSchemaValidator {
    fun validate(file: ForgeBackupFileDto, currentDatabaseVersion: Int): List<String> {
        val errors = mutableListOf<String>()
        if (file.manifest.formatVersion !in SUPPORTED_FORMAT_VERSIONS) {
            errors += "Unsupported backup format version: ${file.manifest.formatVersion}."
        }
        if (file.manifest.databaseVersion > currentDatabaseVersion) {
            errors += "Backup was created by a newer database version. Update the app and try again."
        }
        file.payload.libraryItems.forEach { item ->
            if (item.title.isBlank()) errors += "Library item ${item.id} is missing a title."
        }
        val itemIds = file.payload.libraryItems.map { it.id }.toSet()
        file.payload.progress.forEach { progress ->
            if (progress.libraryItemId !in itemIds) {
                errors += "Progress ${progress.id} references a missing library item."
            }
        }
        file.payload.collectionItems.forEach { ref ->
            if (ref.libraryItemId !in itemIds) errors += "Collection membership references a missing library item."
            if (file.payload.collections.none { it.id == ref.collectionId }) errors += "Collection membership references a missing collection."
        }
        file.payload.chapters.forEach { chapter ->
            if (chapter.libraryItemId !in itemIds) errors += "Chapter ${chapter.id} references a missing library item."
        }
        file.payload.listeningSessions.forEach { session ->
            if (session.libraryItemId !in itemIds) errors += "Listening session ${session.id} references a missing library item."
        }
        return errors
    }

    val SUPPORTED_FORMAT_VERSIONS: IntRange = 1..2
}
