package com.forgeandfable.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Covers the audiobook/ebook position sync end to end against a real (in-memory)
 * Room database, since the interesting behaviour is the fan-out from a single
 * [LibraryRepository.saveProgress] onto sibling rows.
 *
 * Instrumented rather than a plain unit test for the reason given on
 * [BackupImportUseCaseTest][com.forgeandfable.data.backup.BackupImportUseCaseTest]:
 * the JVM source set has no in-memory Room setup.
 */
@RunWith(AndroidJUnit4::class)
class LinkedEditionProgressTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: LibraryRepository

    private var audiobookId = 0L
    private var ebookId = 0L

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LibraryRepository(
            libraryItemDao = db.libraryItemDao(),
            progressDao = db.progressDao(),
            collectionDao = db.collectionDao(),
            bookmarkDao = db.bookmarkDao(),
            listeningPositionHistoryDao = db.listeningPositionHistoryDao(),
            chapterDao = db.chapterDao(),
        )

        runBlocking {
            audiobookId = db.libraryItemDao().insert(
                LibraryItemEntity(
                    title = "The Long Way",
                    author = "A Author",
                    mediaType = MediaType.AUDIOBOOK,
                    format = MediaFormat.M4B,
                    source = ContentSource.LOCAL,
                    sourceId = "audio-1",
                    durationMs = 3_600_000L,
                ),
            )
            ebookId = db.libraryItemDao().insert(
                LibraryItemEntity(
                    title = "Long Way: A Novel",
                    author = "A Author",
                    mediaType = MediaType.EBOOK,
                    format = MediaFormat.PDF,
                    source = ContentSource.LOCAL,
                    sourceId = "ebook-1",
                    pageCount = 400,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun listeningProgressMirrorsOntoTheLinkedEbookAsAPage() = runBlocking {
        repository.linkEditions(audiobookId, ebookId)

        repository.saveProgress(itemId = audiobookId, progress = 0.25, positionMs = 900_000L)

        val ebookProgress = repository.getProgress(ebookId)
        assertNotNull(ebookProgress)
        assertEquals(0.25, ebookProgress!!.progress, 0.0001)
        assertEquals(100, ebookProgress.currentPage)
        assertEquals(audiobookId, ebookProgress.mirroredFromItemId)
    }

    @Test
    fun readingProgressMirrorsOntoTheLinkedAudiobookAsMilliseconds() = runBlocking {
        db.chapterDao().insertAll(
            listOf(
                ChapterEntity(0L, audiobookId, 0, "One", startMs = 0L, endMs = 1_800_000L),
                ChapterEntity(0L, audiobookId, 1, "Two", startMs = 1_800_000L, endMs = 3_600_000L),
            ),
        )
        repository.linkEditions(ebookId, audiobookId)

        repository.saveProgress(itemId = ebookId, progress = 0.5, currentPage = 200)

        val audioProgress = repository.getProgress(audiobookId)
        assertNotNull(audioProgress)
        assertEquals(1_800_000L, audioProgress!!.positionMs)
        assertEquals(1, audioProgress.chapterIndex)
        assertEquals("Two", audioProgress.currentChapter)
    }

    @Test
    fun mirroringDoesNotStealTheContinueSlotFromTheEditionInUse() = runBlocking {
        repository.linkEditions(audiobookId, ebookId)

        repository.saveProgress(itemId = audiobookId, progress = 0.3, positionMs = 1_080_000L)

        // Both rows are written in the same instant, so the mirror is backdated;
        // otherwise "continue listening" could resurface the format you left.
        val lastActive = repository.observeLastActive().first()
        assertEquals(audiobookId, lastActive?.libraryItemId)
    }

    @Test
    fun openingTheOtherEditionClearsItsMirrorMarker() = runBlocking {
        repository.linkEditions(audiobookId, ebookId)
        repository.saveProgress(itemId = audiobookId, progress = 0.25, positionMs = 900_000L)
        assertEquals(audiobookId, repository.getProgress(ebookId)?.mirroredFromItemId)

        // Reading the ebook itself makes its position first-hand again.
        repository.saveProgress(itemId = ebookId, progress = 0.4, currentPage = 160)

        assertNull(repository.getProgress(ebookId)?.mirroredFromItemId)
        assertEquals(0.4, repository.getProgress(audiobookId)!!.progress, 0.0001)
    }

    @Test
    fun linkingImmediatelyCarriesTheExistingPositionAcross() = runBlocking {
        repository.saveProgress(itemId = audiobookId, progress = 0.5, positionMs = 1_800_000L)
        assertNull(repository.getProgress(ebookId))

        repository.linkEditions(audiobookId, ebookId)

        assertEquals(0.5, repository.getProgress(ebookId)!!.progress, 0.0001)
    }

    @Test
    fun unlinkingStopsTheSyncAndLeavesBothPositionsIntact() = runBlocking {
        repository.linkEditions(audiobookId, ebookId)
        repository.saveProgress(itemId = audiobookId, progress = 0.25, positionMs = 900_000L)

        repository.unlinkEdition(ebookId)
        repository.saveProgress(itemId = audiobookId, progress = 0.9, positionMs = 3_240_000L)

        // The ebook keeps the position it had at the moment of unlinking.
        assertEquals(0.25, repository.getProgress(ebookId)!!.progress, 0.0001)
        assertTrue(repository.observeLinkedEditions(audiobookId).first().isEmpty())
    }

    @Test
    fun unlinkingOneSideOfAPairAlsoReleasesTheOther() = runBlocking {
        repository.linkEditions(audiobookId, ebookId)

        repository.unlinkEdition(ebookId)

        // A group of one is meaningless, so the survivor is released too.
        assertNull(repository.getById(audiobookId)?.editionGroupId)
        assertNull(repository.getById(ebookId)?.editionGroupId)
    }

    @Test
    fun candidatesSurfaceTheMatchingTitleOfTheOppositeFormatFirst() = runBlocking {
        db.libraryItemDao().insert(
            LibraryItemEntity(
                title = "Something Else Entirely",
                author = "B Author",
                mediaType = MediaType.EBOOK,
                format = MediaFormat.EPUB,
                source = ContentSource.LOCAL,
                sourceId = "ebook-2",
            ),
        )

        val candidates = repository.editionLinkCandidates(audiobookId)

        // "Long Way: A Novel" normalises onto "The Long Way", so it leads; the
        // unrelated ebook stays reachable behind it.
        assertEquals(ebookId, candidates.first().id)
        assertEquals(2, candidates.size)
        assertTrue(candidates.none { it.mediaType == MediaType.AUDIOBOOK })
    }

    @Test
    fun alreadyLinkedItemsAreNotOfferedAsCandidates() = runBlocking {
        repository.linkEditions(audiobookId, ebookId)

        assertTrue(repository.editionLinkCandidates(audiobookId).none { it.id == ebookId })
    }
}
