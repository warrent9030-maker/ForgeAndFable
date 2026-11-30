package com.forgeandfable.data.backup

import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import kotlinx.serialization.encodeToString
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The device-change round trip, as far as one machine can prove it.
 *
 * A snapshot is written the way [AutoBackupUseCase] writes it, then read back
 * the way a new phone reads it: the file exists, it decodes, its checksum
 * matches the importer's first gate, positions and collections survive, and
 * nothing the README promises to keep local is in the bytes.
 */
class LibrarySnapshotRoundTripTest {

    private val directory: File = Files.createTempDirectory("library-snapshot").toFile()

    @After
    fun cleanUp() {
        directory.deleteRecursively()
    }

    @Test
    fun `a snapshot written on one device restores reading state on the next`() {
        val exportedAt = 1_763_000_000_000L
        writeSnapshot(exportedAt)

        val summary = LibrarySnapshotFiles.summary(directory)
        assertNotNull("the summary is what the restore offer reads", summary)
        assertEquals(2, summary!!.libraryItemCount)
        assertEquals(exportedAt, summary.exportedAt)
        assertTrue(summary.byteSize > 0)

        val restored = BackupJsonCodec.decodeFile(LibrarySnapshotFiles.read(directory)!!)
        assertTrue(BackupSchemaValidator.validate(restored, AppDatabase.VERSION).isEmpty())
        assertEquals(
            "the importer rejects a payload whose checksum does not match",
            restored.manifest.checksum,
            BackupChecksum.sha256(BackupJsonCodec.encodePayload(restored.payload)),
        )
        assertEquals(0.42, restored.payload.progress.single().progress, 0.0001)
        assertEquals("The Locked Tomb", restored.payload.collections.single().name)
        assertEquals(2L, restored.payload.collectionItems.single().libraryItemId)
        assertEquals("Harrow the Ninth", restored.payload.libraryItems[1].title)
    }

    @Test
    fun `nothing that stays on the device travels in the snapshot`() {
        writeSnapshot(exportedAt = 1_763_000_000_000L)
        val raw = LibrarySnapshotFiles.read(directory)!!

        listOf(
            "/storage/emulated/0/Books/harrow.epub",
            "/private/downloads/01.mp3",
            "file:///data/user/0/com.forgeandfable/files/artwork/cover-1.jpg",
            "downloadUrl",
            "localhost:9000/m4b?token=",
            "SYNTHETIC_SCRAPER_SECRET",
            "SYNTHETIC_CDN_SECRET",
        ).forEach { secret ->
            assertFalse("snapshot carries $secret", raw.contains(secret))
        }
        assertTrue("the book itself is still there", raw.contains("Harrow the Ninth"))
    }

    @Test
    fun `a later snapshot replaces the earlier one`() {
        writeSnapshot(exportedAt = 1_763_000_000_000L)
        val first = LibrarySnapshotFiles.file(directory).readBytes()

        writeSnapshot(exportedAt = 1_763_000_900_000L)

        val second = LibrarySnapshotFiles.file(directory).readBytes()
        assertEquals(1_763_000_900_000L, LibrarySnapshotFiles.summary(directory)!!.exportedAt)
        assertFalse("the previous copy must not survive a rewrite", first.contentEquals(second))
        assertEquals(
            "no temporary file is left where Android might copy it",
            listOf(LibrarySnapshotFiles.FILE_NAME),
            directory.list()!!.toList(),
        )
    }

    @Test
    fun `a damaged snapshot reports nothing rather than offering a broken restore`() {
        directory.mkdirs()
        LibrarySnapshotFiles.file(directory).writeText("not gzip")

        assertNull(LibrarySnapshotFiles.summary(directory))
        assertNull(LibrarySnapshotFiles.read(directory))
    }

    @Test
    fun `an empty library is never summarised as restorable`() {
        val empty = backupFile(exportedAt = 1L, payload = BackupPayloadDto())
        LibrarySnapshotFiles.write(directory, BackupJsonCodec.encodeFile(empty))

        assertNull("an empty snapshot would offer a restore that restores nothing", LibrarySnapshotFiles.summary(directory))
    }

    private fun writeSnapshot(exportedAt: Long) {
        val raw = BackupPayloadDto(
            libraryItems = listOf(
                LibraryItemBackupDto(
                    id = 1L,
                    title = "Gideon the Ninth",
                    author = "Tamsyn Muir",
                    mediaType = "EBOOK",
                    format = "EPUB",
                    source = ContentSource.LOCAL.name,
                    sourceId = "local-1",
                    coverUrl = "file:///data/user/0/com.forgeandfable/files/artwork/cover-1.jpg",
                    remoteUrl = "https://cdn.example.test/book.m4b?token=SYNTHETIC_CDN_SECRET",
                ),
                LibraryItemBackupDto(
                    id = 2L,
                    title = "Harrow the Ninth",
                    author = "Tamsyn Muir",
                    mediaType = "AUDIOBOOK",
                    format = "M4B",
                    source = ContentSource.TORBOX.name,
                    sourceId = "durable-torbox",
                    torBoxTorrentId = 42,
                    torBoxAudioParts = BackupJsonCodec.json.encodeToString(
                        listOf(
                            DebridAudioPart(
                                id = 1,
                                displayName = "01.mp3",
                                format = MediaFormat.MP3,
                                downloadUrl = "http://localhost:9000/m4b?token=SYNTHETIC_CDN_SECRET",
                                localPath = "/private/downloads/01.mp3",
                            ),
                        ),
                    ),
                ),
            ),
            progress = listOf(
                ProgressBackupDto(id = 1L, libraryItemId = 1L, progress = 0.42, lastUpdatedAt = 1_763_000_000_000L),
            ),
            collections = listOf(
                CollectionBackupDto(id = 1L, name = "The Locked Tomb", sortOrder = 0),
            ),
            collectionItems = listOf(
                CollectionItemBackupDto(collectionId = 1L, libraryItemId = 2L, addedAt = 1L),
            ),
            scraperConfigs = listOf(
                ScraperConfigBackupDto(
                    id = 1L,
                    name = "Authenticated source",
                    configJson = """
                        {"name":"Source","baseUrl":"https://source.example","auth":{"type":"api-key","key":"SYNTHETIC_SCRAPER_SECRET"}}
                    """.trimIndent(),
                    sourceType = "PASTED_JSON",
                    status = "ACTIVE",
                ),
            ),
        )
        // Exactly the boundary the exporter applies before anything is serialised.
        val payload = BackupSanitizer.sanitizePayload(raw)
        LibrarySnapshotFiles.write(directory, BackupJsonCodec.encodeFile(backupFile(exportedAt, payload)))
    }

    private fun backupFile(exportedAt: Long, payload: BackupPayloadDto): ForgeBackupFileDto =
        ForgeBackupFileDto(
            manifest = BackupManifestDto(
                formatVersion = 2,
                appVersionName = "test",
                appVersionCode = 1,
                databaseVersion = AppDatabase.VERSION,
                exportedAt = exportedAt,
                checksum = BackupChecksum.sha256(BackupJsonCodec.encodePayload(payload)),
            ),
            payload = payload,
        )
}
