package com.forgeandfable.domain.edition

import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.pdf.PdfPaging
import com.forgeandfable.domain.reader.ReaderNavigation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditionProgressMapperTest {

    private fun audiobook(id: Long = 1L, durationMs: Long = 3_600_000L) = LibraryItemEntity(
        id = id,
        title = "The Long Way",
        author = "A Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.LOCAL,
        durationMs = durationMs,
    )

    private fun ebook(id: Long = 2L, pageCount: Int = 0) = LibraryItemEntity(
        id = id,
        title = "The Long Way",
        author = "A Author",
        mediaType = MediaType.EBOOK,
        format = MediaFormat.EPUB,
        source = ContentSource.LOCAL,
        pageCount = pageCount,
    )

    private fun progressAt(fraction: Double, itemId: Long = 2L, at: Long = 1_000L) =
        ProgressEntity(
            id = 5L,
            libraryItemId = itemId,
            progress = fraction,
            lastUpdatedAt = at,
        )

    @Test
    fun mirrorsFractionOntoAudiobookMilliseconds() {
        val mirrored = EditionProgressMapper.mirroredProgress(
            source = progressAt(0.25),
            target = audiobook(durationMs = 3_600_000L),
            existing = null,
        )

        assertEquals(0.25, mirrored.progress, 0.0)
        assertEquals(900_000L, mirrored.positionMs)
        assertEquals(2L, mirrored.mirroredFromItemId)
    }

    @Test
    fun namesTheChapterTheMirroredPositionLandsIn() {
        val chapters = listOf(
            ChapterEntity(1L, 1L, 0, "One", startMs = 0L, endMs = 1_200_000L),
            ChapterEntity(2L, 1L, 1, "Two", startMs = 1_200_000L, endMs = 2_400_000L),
            ChapterEntity(3L, 1L, 2, "Three", startMs = 2_400_000L, endMs = 3_600_000L),
        )

        val mirrored = EditionProgressMapper.mirroredProgress(
            source = progressAt(0.5),
            target = audiobook(durationMs = 3_600_000L),
            existing = null,
            targetChapters = chapters,
        )

        assertEquals(1_800_000L, mirrored.positionMs)
        assertEquals(1, mirrored.chapterIndex)
        assertEquals("Two", mirrored.currentChapter)
    }

    @Test
    fun leavesConcreteFieldsEmptyWhenTheTargetLayoutIsUnknown() {
        // An EPUB has no page count and no ms timeline, so only the fraction and
        // the mirror marker survive — the reader re-derives the rest on open.
        val mirrored = EditionProgressMapper.mirroredProgress(
            source = progressAt(0.4, itemId = 1L),
            target = ebook(pageCount = 0),
            existing = null,
        )

        assertEquals(0.4, mirrored.progress, 0.0)
        assertEquals(0L, mirrored.positionMs)
        assertEquals(0, mirrored.currentPage)
        assertEquals(1L, mirrored.mirroredFromItemId)
    }

    @Test
    fun keepsTheExistingRowIdSoTheUpsertUpdatesInPlace() {
        val existing = ProgressEntity(id = 42L, libraryItemId = 1L, progress = 0.1)

        val mirrored = EditionProgressMapper.mirroredProgress(
            source = progressAt(0.6),
            target = audiobook(),
            existing = existing,
        )

        assertEquals(42L, mirrored.id)
        assertEquals(1L, mirrored.libraryItemId)
    }

    @Test
    fun backdatesTheMirrorSoTheEditionActuallyUsedStaysMostRecent() {
        val source = progressAt(0.6, at = 1_700_000_000_000L)

        val mirrored = EditionProgressMapper.mirroredProgress(
            source = source,
            target = audiobook(),
            existing = null,
        )

        assertTrue(mirrored.lastUpdatedAt < source.lastUpdatedAt)
    }

    @Test
    fun mirroredPageRoundTripsThroughTheReadersOwnPageMath() {
        val target = ebook(pageCount = 200)
        val page = EditionProgressMapper.pageFor(0.25, target)

        assertEquals(50, page)
        assertEquals(0.25, PdfPaging.normalizedProgress(page, 200), 0.0)
    }

    @Test
    fun mirroredFractionLandsInTheSameChapterTheReaderWouldPick() {
        // Read chapter 2 of 4 in the ebook, mirror to audio, and the fraction
        // must still resolve to chapter 2 when a four-chapter reader opens it.
        val fraction = ReaderNavigation.progressForChapter(1, 4, scrollFraction = 0.5)

        assertEquals(1, ReaderNavigation.chapterForProgress(fraction, 4))
    }

    @Test
    fun clampsOutOfRangeFractions() {
        val target = audiobook(durationMs = 1_000L)

        assertEquals(0L, EditionProgressMapper.audioPositionMs(-1.0, target))
        assertEquals(1_000L, EditionProgressMapper.audioPositionMs(2.0, target))
        assertEquals(1, EditionProgressMapper.pageFor(0.0, ebook(pageCount = 10)))
        assertEquals(10, EditionProgressMapper.pageFor(1.0, ebook(pageCount = 10)))
    }

    @Test
    fun workKeyIgnoresArticlesSubtitlesAndFormatWords() {
        assertEquals(
            EditionProgressMapper.workKey("The Long Way", "A. Author"),
            EditionProgressMapper.workKey("Long Way: A Novel (Unabridged)", "A Author"),
        )
    }

    @Test
    fun workKeyStillSeparatesDifferentWorks() {
        assertTrue(
            EditionProgressMapper.workKey("The Long Way", "A Author") !=
                EditionProgressMapper.workKey("The Short Way", "A Author"),
        )
    }

    @Test
    fun chapterLookupFallsBackToTheFirstChapterBeforeAnyStart() {
        val chapters = listOf(
            ChapterEntity(1L, 1L, 0, "One", startMs = 500L),
            ChapterEntity(2L, 1L, 1, "Two", startMs = 1_000L),
        )

        assertEquals("One", EditionProgressMapper.chapterAt(0L, chapters)?.title)
        assertEquals("Two", EditionProgressMapper.chapterAt(5_000L, chapters)?.title)
        assertNull(EditionProgressMapper.chapterAt(0L, emptyList()))
    }
}
