package com.forgeandfable.data.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.storage.ManagedStorageRoots
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadRemovalTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var downloads: File
    private lateinit var imports: File

    @Before
    fun roots() {
        val filesDir = temp.newFolder("files")
        downloads = ManagedStorageRoots.downloads(filesDir).apply { mkdirs() }
        imports = ManagedStorageRoots.imports(filesDir).apply { mkdirs() }
    }

    // ── Eligibility ────────────────────────────────────────────

    @Test
    fun debridDownloadInTheDownloadsFolderIsRemovable() {
        val book = debridBook(localFilePath = file(downloads, "dune.epub").path)

        val eligibility = DownloadRemovalPolicy.eligibility(book, downloads, imports, isLocked = false)

        assertEquals(DownloadRemovalEligibility.Removable(listOf(book.localFilePath!!)), eligibility)
    }

    @Test
    fun importedFilesAreNeverOffered() {
        val book = debridBook(localFilePath = file(imports, "mine.epub").path)

        assertEquals(
            DownloadRemovalEligibility.Imported,
            DownloadRemovalPolicy.eligibility(book, downloads, imports, isLocked = false),
        )
    }

    @Test
    fun runningPausedOrQueuedTransfersAreLeftAlone() {
        listOf(
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED,
            DownloadStatus.QUEUED,
            DownloadStatus.WAITING,
        ).forEach { status ->
            val book = debridBook(localFilePath = file(downloads, "part-$status.m4b").path, status = status)
            assertEquals(
                status.name,
                DownloadRemovalEligibility.Busy,
                DownloadRemovalPolicy.eligibility(book, downloads, imports, isLocked = false),
            )
        }
    }

    @Test
    fun aLockedItemIsBusy() {
        val book = debridBook(localFilePath = file(downloads, "a.epub").path)

        assertEquals(
            DownloadRemovalEligibility.Busy,
            DownloadRemovalPolicy.eligibility(book, downloads, imports, isLocked = true),
        )
    }

    @Test
    fun aFinishedDownloadBecomesRemovableOnceItsLockIsReleased() {
        // WAR-53: the row is written DOWNLOADED while the lock is still held.
        val book = debridBook(localFilePath = file(downloads, "done.m4b").path)

        assertEquals(
            DownloadRemovalEligibility.Busy,
            DownloadRemovalPolicy.eligibility(book, downloads, imports, isLocked = true),
        )
        assertTrue(
            DownloadRemovalPolicy.eligibility(book, downloads, imports, isLocked = false)
                is DownloadRemovalEligibility.Removable,
        )
    }

    @Test
    fun filesOutsideTheDownloadsFolderOrWithoutADebridRecordAreNotRemovable() {
        val outside = temp.newFile("elsewhere.epub")
        assertEquals(
            DownloadRemovalEligibility.NotRemovable,
            DownloadRemovalPolicy.eligibility(debridBook(localFilePath = outside.path), downloads, imports, false),
        )
        val noDebrid = debridBook(localFilePath = file(downloads, "b.epub").path)
            .copy(torBoxTorrentId = null, source = ContentSource.AUDIBLE)
        assertEquals(
            DownloadRemovalEligibility.NotRemovable,
            DownloadRemovalPolicy.eligibility(noDebrid, downloads, imports, false),
        )
        assertEquals(
            DownloadRemovalEligibility.NotRemovable,
            DownloadRemovalPolicy.eligibility(debridBook(localFilePath = null), downloads, imports, false),
        )
    }

    // ── Removal keeps the book ─────────────────────────────────

    @Test
    fun removingDeletesOnlyTheDownloadAndKeepsTheRow() = runBlocking {
        val partA = file(downloads, "book/part1.m4b", size = 300)
        val partB = file(downloads, "book/part2.m4b", size = 200)
        val book = debridBook(localFilePath = null, mediaType = MediaType.AUDIOBOOK).copy(
            localPartPaths = DebridAudioParts.encodeLocalPaths(listOf(partA.path, partB.path)),
            localPartDurationsMs = DebridAudioParts.encodeLocalDurations(listOf(1_000L, 2_000L)),
            torBoxAudioParts = DebridAudioParts.encode(
                listOf(
                    DebridAudioPart(id = 1, displayName = "Part 1", localPath = partA.path),
                    DebridAudioPart(id = 2, displayName = "Part 2", localPath = partB.path),
                ),
            ),
            isFinished = true,
        )
        var saved: LibraryItemEntity? = null

        val result = DownloadRemovalPolicy.remove(book, downloads, imports, isLocked = false) { saved = it }

        assertEquals(DownloadRemovalResult.Removed(500L), result)
        assertFalse(partA.exists())
        assertFalse(partB.exists())
        val row = requireNotNull(saved)
        // Same row: identity, finish state and remote parts survive.
        assertEquals(book.id, row.id)
        assertEquals(book.sourceId, row.sourceId)
        assertEquals(book.torBoxTorrentId, row.torBoxTorrentId)
        assertTrue(row.isFinished)
        assertEquals(DownloadStatus.NONE, row.downloadStatus)
        assertNull(row.localPartPaths)
        assertNull(row.localPartDurationsMs)
        val parts = DebridAudioParts.decode(row.torBoxAudioParts)
        assertEquals(listOf(1, 2), parts.map { it.id })
        assertTrue(parts.all { it.localPath == null })
    }

    @Test
    fun refusedRemovalDeletesNothingAndSavesNothing() = runBlocking {
        val imported = file(imports, "mine.epub")
        var saved = false

        val result = DownloadRemovalPolicy.remove(
            debridBook(localFilePath = imported.path),
            downloads,
            imports,
            isLocked = false,
        ) { saved = true }

        assertEquals(DownloadRemovalResult.Refused(DownloadRemovalEligibility.Imported), result)
        assertTrue(imported.exists())
        assertFalse(saved)
    }

    // ── Auto-remove ────────────────────────────────────────────

    @Test
    fun autoRemoveNeedsTheSettingAndAFinishedBook() {
        val finished = debridBook(localFilePath = null).copy(isFinished = true)
        val unfinished = finished.copy(isFinished = false)

        assertTrue(DownloadRemovalPolicy.shouldAutoRemove(settingOn = true, item = finished))
        assertFalse(DownloadRemovalPolicy.shouldAutoRemove(settingOn = false, item = finished))
        assertFalse(DownloadRemovalPolicy.shouldAutoRemove(settingOn = true, item = unfinished))
    }

    private fun file(root: File, name: String, size: Int = 100): File =
        File(root, name).apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(size))
        }

    private fun debridBook(
        localFilePath: String?,
        status: DownloadStatus = DownloadStatus.DOWNLOADED,
        mediaType: MediaType = MediaType.EBOOK,
    ) = LibraryItemEntity(
        id = 42L,
        title = "Dune",
        author = "Frank Herbert",
        mediaType = mediaType,
        format = if (mediaType == MediaType.AUDIOBOOK) MediaFormat.M4B else MediaFormat.EPUB,
        source = ContentSource.TORBOX,
        sourceId = "torbox:123",
        torBoxTorrentId = 123,
        localFilePath = localFilePath,
        downloadStatus = status,
    )
}
