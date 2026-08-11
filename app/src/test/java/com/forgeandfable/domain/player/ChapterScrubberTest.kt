package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterScrubberTest {

    private fun chapters(count: Int, lengthMs: Long = 60_000L): List<PlayerChapter> =
        (0 until count).map { index ->
            PlayerChapter(title = "Chapter ${index + 1}", startMs = index * lengthMs)
        }

    @Test
    fun eachChapterBecomesOneSegment() {
        val model = ChapterScrubber.model(
            positionMs = 0L,
            durationMs = 300_000L,
            chapters = chapters(5),
            currentChapterIndex = 0,
        )

        assertTrue(model.hasChapters)
        assertEquals(5, model.segments.size)
        assertEquals(5, model.totalChapters)
        assertEquals(listOf(0, 1, 2, 3, 4), model.segments.map { it.chapterIndex })
    }

    @Test
    fun playedChaptersAreFullAndLaterChaptersAreEmpty() {
        val model = ChapterScrubber.model(
            positionMs = 150_000L, // halfway through chapter 3
            durationMs = 300_000L,
            chapters = chapters(5),
            currentChapterIndex = 2,
        )

        assertEquals(1f, model.segments[0].fillFraction, 0.001f)
        assertEquals(1f, model.segments[1].fillFraction, 0.001f)
        assertEquals(0.5f, model.segments[2].fillFraction, 0.001f)
        assertEquals(0f, model.segments[3].fillFraction, 0.001f)
        assertTrue(model.segments[2].isCurrent)
    }

    @Test
    fun longChaptersWeighMoreThanShortOnesWithinClamp() {
        val model = ChapterScrubber.model(
            positionMs = 0L,
            durationMs = 400_000L,
            chapters = listOf(
                PlayerChapter("Short", 0L, 20_000L),
                PlayerChapter("Long", 20_000L, 400_000L),
            ),
            currentChapterIndex = 0,
        )

        assertTrue(model.segments[1].weight > model.segments[0].weight)
        assertTrue(model.segments.all { it.weight in 0.55f..2.0f })
    }

    @Test
    fun windowsAroundCurrentChapterWhenBookHasManyChapters() {
        val model = ChapterScrubber.model(
            positionMs = 20 * 60_000L,
            durationMs = 40 * 60_000L,
            chapters = chapters(40),
            currentChapterIndex = 20,
            maxSegments = 9,
        )

        assertEquals(9, model.segments.size)
        assertEquals(40, model.totalChapters)
        assertEquals(listOf(16, 17, 18, 19, 20, 21, 22, 23, 24), model.segments.map { it.chapterIndex })
        assertTrue(model.hasEarlierChapters)
        assertTrue(model.hasLaterChapters)
    }

    @Test
    fun windowClampsAtTheStartAndEndOfTheBook() {
        val atStart = ChapterScrubber.model(
            positionMs = 0L,
            durationMs = 40 * 60_000L,
            chapters = chapters(40),
            currentChapterIndex = 0,
            maxSegments = 9,
        )
        assertEquals(0, atStart.segments.first().chapterIndex)
        assertFalse(atStart.hasEarlierChapters)
        assertTrue(atStart.hasLaterChapters)

        val atEnd = ChapterScrubber.model(
            positionMs = 39 * 60_000L,
            durationMs = 40 * 60_000L,
            chapters = chapters(40),
            currentChapterIndex = 39,
            maxSegments = 9,
        )
        assertEquals(39, atEnd.segments.last().chapterIndex)
        assertTrue(atEnd.hasEarlierChapters)
        assertFalse(atEnd.hasLaterChapters)
    }

    @Test
    fun booksWithoutChaptersFallBackToASingleBookProgressSegment() {
        val model = ChapterScrubber.model(
            positionMs = 90_000L,
            durationMs = 360_000L,
            chapters = emptyList(),
            currentChapterIndex = -1,
        )

        assertFalse(model.hasChapters)
        assertEquals(1, model.segments.size)
        assertEquals(ScrubberSegment.NO_CHAPTER, model.segments.single().chapterIndex)
        assertEquals(0.25f, model.segments.single().fillFraction, 0.001f)
    }

    @Test
    fun unknownDurationDoesNotDivideByZero() {
        val model = ChapterScrubber.model(
            positionMs = 5_000L,
            durationMs = 0L,
            chapters = emptyList(),
            currentChapterIndex = -1,
        )

        assertFalse(model.hasChapters)
        assertEquals(0f, model.segments.single().fillFraction, 0.001f)
    }

    @Test
    fun chaptersWithoutMeasurableSpansFallBackToThePlainBar() {
        // A single zero-length marker carries no more shape than the plain bar.
        val model = ChapterScrubber.model(
            positionMs = 1_000L,
            durationMs = 0L,
            chapters = listOf(PlayerChapter("Only", 0L)),
            currentChapterIndex = 0,
        )

        assertFalse(model.hasChapters)
        assertEquals(1, model.segments.size)
    }

    @Test
    fun currentChapterIsDerivedFromPositionWhenIndexIsUnset() {
        val model = ChapterScrubber.model(
            positionMs = 190_000L,
            durationMs = 300_000L,
            chapters = chapters(5),
            currentChapterIndex = -1,
        )

        assertEquals(3, model.segments.single { it.isCurrent }.chapterIndex)
    }

    @Test
    fun unsortedChaptersAreOrderedByStartTime() {
        val model = ChapterScrubber.model(
            positionMs = 0L,
            durationMs = 180_000L,
            chapters = listOf(
                PlayerChapter("Third", 120_000L),
                PlayerChapter("First", 0L),
                PlayerChapter("Second", 60_000L),
            ),
            currentChapterIndex = 0,
        )

        assertEquals(listOf("First", "Second", "Third"), model.segments.map { it.label })
    }
}
