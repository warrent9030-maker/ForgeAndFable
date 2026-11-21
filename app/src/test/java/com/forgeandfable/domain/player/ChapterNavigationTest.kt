package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterNavigationTest {
    private val chapters = listOf(10_000L, 30_000L, 60_000L).mapIndexed { index, start ->
        PlayerChapter("Chapter $index", start)
    }

    @Test
    fun beforeFirstMarkerRewindsToBookBeginning() {
        assertEquals(0L, ChapterNavigation.previousStartMs(chapters, 7_000))
        assertEquals(0L, ChapterNavigation.previousStartMs(chapters, 0))
    }

    @Test
    fun afterThresholdRestartsCurrentChapter() {
        assertEquals(60_000L, ChapterNavigation.previousStartMs(chapters, 65_001))
    }

    @Test
    fun atOrNearStartGoesToPreviousChapter() {
        assertEquals(30_000L, ChapterNavigation.previousStartMs(chapters, 60_000))
        assertEquals(30_000L, ChapterNavigation.previousStartMs(chapters, 65_000))
    }

    @Test
    fun nearFirstChapterStartRewindsThroughIntro() {
        assertEquals(0L, ChapterNavigation.previousStartMs(chapters, 10_000))
        assertEquals(0L, ChapterNavigation.previousStartMs(chapters, 15_000))
    }

    @Test
    fun beyondThresholdRestartsFirstChapter() {
        assertEquals(10_000L, ChapterNavigation.previousStartMs(chapters, 17_000))
    }

    @Test
    fun noChaptersHasNoTarget() {
        assertNull(ChapterNavigation.previousStartMs(emptyList(), 7_000))
    }

    @Test
    fun strictPreviousAlwaysGoesToPrecedingChapter() {
        assertEquals(30_000L, ChapterNavigation.previousChapterStartMs(chapters, 60_000))
        assertEquals(30_000L, ChapterNavigation.previousChapterStartMs(chapters, 65_000))
        assertEquals(30_000L, ChapterNavigation.previousChapterStartMs(chapters, 90_000))
    }

    @Test
    fun strictPreviousInFirstChapterOrIntroGoesToZero() {
        assertEquals(0L, ChapterNavigation.previousChapterStartMs(chapters, 0))
        assertEquals(0L, ChapterNavigation.previousChapterStartMs(chapters, 7_000))
        assertEquals(0L, ChapterNavigation.previousChapterStartMs(chapters, 10_000))
        assertEquals(0L, ChapterNavigation.previousChapterStartMs(chapters, 29_000))
    }

    @Test
    fun strictPreviousWithoutChaptersHasNoTarget() {
        assertNull(ChapterNavigation.previousChapterStartMs(emptyList(), 7_000))
    }
}
