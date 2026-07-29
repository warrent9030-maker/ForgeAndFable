package com.forgeandfable.data.backup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSchemaValidatorTest {
    @Test
    fun detectsMissingTitleOrphanedProgressAndFutureDatabase() {
        val file = ForgeBackupFileDto(
            manifest = BackupManifestDto(
                appVersionName = "future",
                appVersionCode = 99,
                databaseVersion = 99,
                exportedAt = 1L,
                checksum = "checksum",
            ),
            payload = BackupPayloadDto(
                libraryItems = listOf(
                    LibraryItemBackupDto(
                        id = 1,
                        title = "",
                        author = "Author",
                        mediaType = "EBOOK",
                        format = "EPUB",
                        source = "LOCAL",
                    ),
                ),
                progress = listOf(ProgressBackupDto(id = 1, libraryItemId = 42)),
            ),
        )

        val errors = BackupSchemaValidator.validate(file, currentDatabaseVersion = 19)

        assertTrue(errors.any { it.contains("newer database", ignoreCase = true) })
        assertTrue(errors.any { it.contains("missing a title", ignoreCase = true) })
        assertTrue(errors.any { it.contains("missing library item", ignoreCase = true) })
    }

    @Test
    fun acceptsV1AndV2ButRejectsFutureFormat() {
        fun file(version: Int) = ForgeBackupFileDto(
            BackupManifestDto(version, "test", 1, 1, 1, "x"),
            BackupPayloadDto(),
        )
        assertFalse(BackupSchemaValidator.validate(file(1), 20).any { it.contains("Unsupported") })
        assertFalse(BackupSchemaValidator.validate(file(2), 20).any { it.contains("Unsupported") })
        assertTrue(BackupSchemaValidator.validate(file(3), 20).any { it.contains("Unsupported") })
    }
}
