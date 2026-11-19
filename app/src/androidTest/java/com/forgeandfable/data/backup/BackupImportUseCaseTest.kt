package com.forgeandfable.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises [BackupImportUseCase.importPayload] against a real (in-memory) Room database —
 * this is the code path that was silently wiping local files on restore. Runs as an
 * instrumented test (rather than a plain unit test) because there is no in-memory-Room or
 * mocking setup available for the JVM test source set in this project; see
 * [AppDatabaseMigrationTest][com.forgeandfable.data.local.AppDatabaseMigrationTest] for the
 * same pattern applied to migrations.
 */
@RunWith(AndroidJUnit4::class)
class BackupImportUseCaseTest {
    private lateinit var db: AppDatabase
    private lateinit var useCase: BackupImportUseCase

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        useCase = BackupImportUseCase(
            context = context,
            db = db,
            libraryItemDao = db.libraryItemDao(),
            progressDao = db.progressDao(),
            userSettingsDao = db.userSettingsDao(),
            scraperConfigDao = db.scraperConfigDao(),
            playbackSpeedOverrideDao = db.playbackSpeedOverrideDao(),
            bookmarkDao = db.bookmarkDao(),
            collectionDao = db.collectionDao(),
            chapterDao = db.chapterDao(),
            listeningSessionDao = db.listeningSessionDao(),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun mergingOntoAnExistingDownloadedItemPreservesItsLocalFile() = runBlocking {
        val existingId = db.libraryItemDao().insert(
            LibraryItemEntity(
                title = "Old Title",
                author = "Author",
                mediaType = MediaType.AUDIOBOOK,
                format = MediaFormat.M4B,
                source = ContentSource.TORBOX,
                sourceId = "tb-1",
                localFilePath = "/storage/books/existing-part1.m4b",
                localPartPaths = "[\"/storage/books/existing-part1.m4b\",\"/storage/books/existing-part2.m4b\"]",
                localPartDurationsMs = "[1000,2000]",
                torBoxAudioParts = "[{\"id\":11,\"localPath\":\"/storage/books/existing-part1.m4b\"}]",
                downloadStatus = DownloadStatus.DOWNLOADED,
                streamPrepareTorrentId = "torrent-77",
                streamPrepareProvider = "TORBOX",
                streamPrepareStartedAt = 1757000000000,
            ),
        )

        val payload = BackupPayloadDto(
            libraryItems = listOf(
                LibraryItemBackupDto(
                    id = 1,
                    title = "Reconciled Title",
                    author = "Author",
                    mediaType = "AUDIOBOOK",
                    format = "M4B",
                    source = "TORBOX",
                    sourceId = "tb-1",
                    torBoxTorrentId = 555,
                    torBoxFileId = 777,
                    // Mirrors what a real restore payload looks like: BackupSanitizer strips
                    // every part.localPath before this ever reaches importPayload.
                    torBoxAudioParts = "[{\"id\":11,\"localPath\":null}]",
                ),
            ),
        )

        val summary = useCase.importPayload(payload)

        val merged = db.libraryItemDao().getAllSync().single { it.id == existingId }
        assertEquals("Reconciled Title", merged.title)
        assertEquals("/storage/books/existing-part1.m4b", merged.localFilePath)
        assertEquals(
            "[\"/storage/books/existing-part1.m4b\",\"/storage/books/existing-part2.m4b\"]",
            merged.localPartPaths,
        )
        assertEquals("[1000,2000]", merged.localPartDurationsMs)
        assertEquals(
            "[{\"id\":11,\"localPath\":\"/storage/books/existing-part1.m4b\"}]",
            merged.torBoxAudioParts,
        )
        assertEquals(DownloadStatus.DOWNLOADED, merged.downloadStatus)
        assertEquals("torrent-77", merged.streamPrepareTorrentId)
        assertEquals("TORBOX", merged.streamPrepareProvider)
        assertEquals(1757000000000, merged.streamPrepareStartedAt)
        assertEquals(1, summary.mergedItems)
        assertEquals(0, summary.importedItems)
        assertTrue(summary.redownloadableItemIds.isEmpty())
        assertEquals(0, summary.needingRedownload)
    }

    @Test
    fun newDebridItemWithoutALocalFileIsMarkedRedownloadable() = runBlocking {
        val payload = BackupPayloadDto(
            libraryItems = listOf(
                LibraryItemBackupDto(
                    id = 1,
                    title = "New Book",
                    author = "Author",
                    mediaType = "AUDIOBOOK",
                    format = "M4B",
                    source = "REAL_DEBRID",
                    sourceId = "rd-1",
                    realDebridTorrentId = "torrent-1",
                    realDebridFileId = 2,
                ),
            ),
        )

        val summary = useCase.importPayload(payload)

        assertEquals(1, summary.importedItems)
        assertEquals(1, summary.needingRedownload)
        val newId = db.libraryItemDao().getAllSync().single().id
        assertEquals(listOf(newId), summary.redownloadableItemIds)
    }

    @Test
    fun newLocalOnlyItemIsNeverMarkedRedownloadable() = runBlocking {
        val payload = BackupPayloadDto(
            libraryItems = listOf(
                LibraryItemBackupDto(
                    id = 1,
                    title = "Local Book",
                    author = "Author",
                    mediaType = "EBOOK",
                    format = "EPUB",
                    source = "LOCAL",
                    sourceId = "hash-1",
                ),
            ),
        )

        val summary = useCase.importPayload(payload)

        assertEquals(1, summary.importedItems)
        assertEquals(0, summary.needingRedownload)
        assertTrue(summary.redownloadableItemIds.isEmpty())
    }

    @Test
    fun bookmarkReferencingAnUnresolvedItemIsSkippedAndReportedAsAWarning() = runBlocking {
        val payload = BackupPayloadDto(
            // No libraryItems entry for id 404, so idMap will never contain it.
            bookmarks = listOf(
                BookmarkBackupDto(id = 1, libraryItemId = 404L, mediaType = "EBOOK"),
            ),
        )

        val summary = useCase.importPayload(payload)

        assertFalse(summary.warnings.isEmpty())
        assertTrue(summary.warnings.any { it.contains("bookmarks", ignoreCase = true) })
    }

    @Test
    fun importingTheSameBackupTwiceDoesNotDuplicateBookmarksOrHighlights() = runBlocking {
        val payload = BackupPayloadDto(
            libraryItems = listOf(
                LibraryItemBackupDto(
                    id = 1,
                    title = "Local Book",
                    author = "Author",
                    mediaType = "EBOOK",
                    format = "EPUB",
                    source = "LOCAL",
                    sourceId = "hash-1",
                ),
            ),
            bookmarks = listOf(
                BookmarkBackupDto(id = 1, libraryItemId = 1L, mediaType = "EBOOK", chapterIndex = 2, scrollFraction = 0.25),
                BookmarkBackupDto(id = 2, libraryItemId = 1L, mediaType = "EBOOK", chapterIndex = 5, scrollFraction = 0.5),
            ),
            highlights = listOf(
                HighlightBackupDto(id = 1, libraryItemId = 1L, chapterIndex = 2, selectedText = "A passage", locator = "chapter:2;scroll:0.25"),
            ),
        )

        useCase.importPayload(payload)
        useCase.importPayload(payload)

        assertEquals(2, db.bookmarkDao().getAllBookmarksSync().size)
        assertEquals(1, db.bookmarkDao().getAllHighlightsSync().size)
    }

    @Test
    fun scraperConfigsWithTheSameNameButDifferentUrlDoNotCollide() = runBlocking {
        val existingId = db.scraperConfigDao().insert(
            ScraperConfigEntity(
                name = "MyAPI",
                configJson = "{\"existing\":true}",
                sourceType = ScraperSourceType.URL,
                sourceUrl = "https://a.example.com",
                status = ScraperStatus.ACTIVE,
            ),
        )

        val payload = BackupPayloadDto(
            scraperConfigs = listOf(
                ScraperConfigBackupDto(
                    id = 1,
                    name = "MyAPI",
                    configJson = "{\"restored\":true}",
                    sourceType = "URL",
                    sourceUrl = "https://b.example.com",
                    status = "ACTIVE",
                ),
            ),
        )

        useCase.importPayload(payload)

        val configs = db.scraperConfigDao().getAllSync()
        assertEquals(2, configs.size)
        val untouched = configs.single { it.id == existingId }
        assertEquals("{\"existing\":true}", untouched.configJson)
    }
}
