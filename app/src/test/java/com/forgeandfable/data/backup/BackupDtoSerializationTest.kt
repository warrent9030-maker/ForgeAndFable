package com.forgeandfable.data.backup

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
                        audiobookDeliveryOverride = "STREAM_FIRST",
                    ),
                ),
                progress = listOf(ProgressBackupDto(id = 1, libraryItemId = 1, chapterIndex = 2)),
                userSettings = UserSettingsBackupDto(
                    fontSize = 20,
                    kindleEmail = "test@kindle.com",
                    audiobookDeliveryPreference = "DOWNLOAD_FIRST",
                ),
            ),
        )

        val json = Json.encodeToString(file)
        val decoded = Json.decodeFromString<ForgeBackupFileDto>(json)

        assertEquals(file, decoded)
        assertEquals("DOWNLOAD_FIRST", decoded.payload.userSettings?.audiobookDeliveryPreference)
        assertEquals("STREAM_FIRST", decoded.payload.libraryItems.single().audiobookDeliveryOverride)
    }

    @Test
    fun oldPayloadDecodesWithStreamFirstAndNoBookOverride() {
        val json = """
            {
              "manifest":{"appVersionName":"old","appVersionCode":1,"databaseVersion":11,"exportedAt":1,"checksum":"x"},
              "payload":{
                "libraryItems":[{"id":1,"title":"Book","author":"Author","mediaType":"AUDIOBOOK","format":"MP3","source":"LOCAL"}],
                "userSettings":{}
              }
            }
        """.trimIndent()

        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString<ForgeBackupFileDto>(json).payload

        assertEquals("STREAM_FIRST", decoded.userSettings?.audiobookDeliveryPreference)
        assertNull(decoded.libraryItems.single().audiobookDeliveryOverride)
    }

    @Test
    fun unknownImportedDeliveryValuesAreNormalized() {
        assertEquals("STREAM_FIRST", normalizeAudiobookDeliveryPreference("future-global-value"))
        assertNull(normalizeAudiobookDeliveryOverride("future-override-value"))
        assertEquals("STREAM_FIRST", normalizeAudiobookDeliveryOverride("STREAM_FIRST"))
        assertEquals("DOWNLOAD_FIRST", normalizeAudiobookDeliveryOverride("DOWNLOAD_FIRST"))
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
