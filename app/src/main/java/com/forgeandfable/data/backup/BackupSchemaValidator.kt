package com.forgeandfable.data.backup

object BackupSchemaValidator {
    fun validate(file: ForgeBackupFileDto, currentDatabaseVersion: Int): List<String> {
        val errors = mutableListOf<String>()
        if (file.manifest.formatVersion != 1) {
            errors += "Unsupported backup format version."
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
        return errors
    }
}
