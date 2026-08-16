package com.forgeandfable.data.backup

import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.scraper.ScraperConfigSecurity
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSanitizerTest {
    @Test
    fun serializedProviderPayloadContainsNoTokensOrTransientUrls() {
        val torboxSingle = "https://cdn.torbox.test/book.m4b?token=SYNTHETIC_TORBOX_SECRET&expires=1"
        val realDebridSingle = "https://cdn.real-debrid.test/book.m4b?access_token=SYNTHETIC_RD_SECRET"
        val torboxParts = legacyParts(
            DebridAudioPart(
                id = 1,
                displayName = "01.mp3",
                format = MediaFormat.MP3,
                downloadUrl = torboxSingle,
                localPath = "/private/downloads/01.mp3",
            ),
        )
        val realDebridParts = legacyParts(
            DebridAudioPart(
                id = 2,
                displayName = "02.mp3",
                format = MediaFormat.MP3,
                downloadUrl = realDebridSingle,
                localPath = "/private/downloads/02.mp3",
            ),
        )
        val payload = BackupPayloadDto(
            libraryItems = listOf(
                providerItem(ContentSource.TORBOX, torboxSingle),
                providerItem(ContentSource.REAL_DEBRID, realDebridSingle),
                providerItem(ContentSource.TORBOX, torboxSingle, torboxParts),
                providerItem(ContentSource.REAL_DEBRID, realDebridSingle, realDebridParts),
            ),
            scraperConfigs = listOf(
                ScraperConfigBackupDto(
                    id = 1,
                    name = "Authenticated source",
                    configJson = """
                        {"name":"Source","baseUrl":"https://source.example","auth":{"type":"api-key","key":"SYNTHETIC_SCRAPER_SECRET"},"endpoints":{"search":{"path":"/search","responseMapping":{"titlePath":"$.title","authorPath":"$.author"}}}}
                    """.trimIndent(),
                    sourceType = "PASTED_JSON",
                    status = "ACTIVE",
                    errorMessage = "Authorization: Bearer SYNTHETIC_BEARER_SECRET",
                ),
            ),
        )
        val sanitized = BackupSanitizer.sanitizePayload(payload)
        val payloadJson = BackupJsonCodec.encodePayload(sanitized)
        val fileJson = BackupJsonCodec.encodeFile(
            ForgeBackupFileDto(
                manifest = BackupManifestDto(
                    appVersionName = "test",
                    appVersionCode = 1,
                    databaseVersion = 24,
                    exportedAt = 1L,
                    checksum = BackupChecksum.sha256(payloadJson),
                ),
                payload = sanitized,
            ),
        )

        assertNull(sanitized.libraryItems[0].remoteUrl)
        assertNull(sanitized.libraryItems[1].remoteUrl)
        assertFalse(fileJson.contains("token=", ignoreCase = true))
        assertFalse(fileJson.contains("api_key=", ignoreCase = true))
        assertFalse(fileJson.contains("access_token=", ignoreCase = true))
        assertFalse(fileJson.contains("SYNTHETIC_TORBOX_SECRET"))
        assertFalse(fileJson.contains("SYNTHETIC_RD_SECRET"))
        assertFalse(fileJson.contains("SYNTHETIC_SCRAPER_SECRET"))
        assertFalse(fileJson.contains("SYNTHETIC_BEARER_SECRET"))
        assertFalse(fileJson.contains("cdn.torbox.test"))
        assertFalse(fileJson.contains("cdn.real-debrid.test"))
        assertFalse(fileJson.contains("\"downloadUrl\":\"https://"))
        assertFalse(fileJson.contains("/private/downloads/"))
        sanitized.libraryItems
            .mapNotNull { it.torBoxAudioParts }
            .flatMap(DebridAudioParts::decode)
            .forEach { part -> assertNull(part.downloadUrl) }
        assertTrue(fileJson.contains("Authenticated source"))
        assertTrue(
            ScraperConfigSecurity.sanitizeForBackupJson(payload.scraperConfigs.single().configJson)
                .contains("baseUrl"),
        )
    }

    @Test
    fun locallyImportedArtworkIsStrippedButRemoteCoversSurvive() {
        val payload = BackupPayloadDto(
            libraryItems = listOf(
                localItem(id = 1L, coverUrl = "file:///data/user/0/app/files/artwork/cover-1.jpg"),
                localItem(id = 2L, coverUrl = "https://example.test/cover.jpg"),
            ),
        )

        val sanitized = BackupSanitizer.sanitizePayload(payload)

        // The bytes are not in the payload and the path would not resolve on
        // another device, so the local pick is dropped rather than exported.
        assertNull(sanitized.libraryItems.single { it.id == 1L }.coverUrl)
        assertEquals(
            "https://example.test/cover.jpg",
            sanitized.libraryItems.single { it.id == 2L }.coverUrl,
        )
        assertFalse(BackupJsonCodec.json.encodeToString(sanitized).contains("/files/artwork/"))
    }

    @Test
    fun releaseDateSurvivesSanitising() {
        val payload = BackupPayloadDto(
            libraryItems = listOf(localItem(id = 3L, releaseDate = "2019-03-14")),
        )

        assertEquals(
            "2019-03-14",
            BackupSanitizer.sanitizePayload(payload).libraryItems.single().releaseDate,
        )
    }

    private fun localItem(
        id: Long,
        coverUrl: String? = null,
        releaseDate: String? = null,
    ) = LibraryItemBackupDto(
        id = id,
        title = "Book",
        author = "Author",
        mediaType = "EBOOK",
        format = "EPUB",
        source = ContentSource.LOCAL.name,
        sourceId = "local-$id",
        coverUrl = coverUrl,
        releaseDate = releaseDate,
    )

    private fun providerItem(
        source: ContentSource,
        remoteUrl: String,
        parts: String? = null,
    ) = LibraryItemBackupDto(
        id = source.ordinal.toLong() + (parts?.hashCode()?.toLong() ?: 10L),
        title = "Book",
        author = "Author",
        mediaType = "AUDIOBOOK",
        format = "M4B",
        source = source.name,
        sourceId = "durable-${source.name}",
        remoteUrl = remoteUrl,
        torBoxAudioParts = parts,
        torBoxTorrentId = if (source == ContentSource.TORBOX) 42 else null,
        realDebridTorrentId = if (source == ContentSource.REAL_DEBRID) "rd-42" else null,
    )

    private fun legacyParts(part: DebridAudioPart): String =
        BackupJsonCodec.json.encodeToString(listOf(part))
}
