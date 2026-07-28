package com.forgeandfable.data.backup

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupDtoSerializationTest {
    @Test
    fun backupDtoRoundTripsThroughJson() {
        val file = ForgeBackupFileDto(
            manifest = BackupManifestDto(
                appVersionName = "test",
                appVersionCode = 1,
                databaseVersion = 11,
                exportedAt = 123L,
                checksum = "abc",
            ),
            payload = BackupPayloadDto(
                libraryItems = listOf(
                    LibraryItemBackupDto(
                        id = 1,
                        title = "Book",
                        author = "Author",
                        mediaType = "EBOOK",
                        format = "EPUB",
                        source = "LOCAL",
                    ),
                ),
                progress = listOf(ProgressBackupDto(id = 1, libraryItemId = 1, chapterIndex = 2)),
                userSettings = UserSettingsBackupDto(fontSize = 20, kindleEmail = "test@kindle.com"),
            ),
        )

        val json = Json.encodeToString(file)
        assertEquals(file, Json.decodeFromString<ForgeBackupFileDto>(json))
    }

    @Test
    fun v1PayloadDecodesWithV2Defaults() {
        val json = """
            {"manifest":{"appVersionName":"old","appVersionCode":1,"databaseVersion":11,"exportedAt":1,"checksum":"x"},"payload":{"libraryItems":[]}}
        """.trimIndent()
        val file = Json { ignoreUnknownKeys = true }.decodeFromString<ForgeBackupFileDto>(json)
        assertEquals(1, file.manifest.formatVersion)
        assertTrue(file.payload.collections.isEmpty())
        assertTrue(file.payload.collectionItems.isEmpty())
        assertTrue(file.payload.chapters.isEmpty())
        assertTrue(file.payload.listeningSessions.isEmpty())
    }
}
