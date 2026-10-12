package com.forgeandfable.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderNavigationTest {
    @Test
    fun clampChapterKeepsIndexInsideAvailableChapters() {
        assertEquals(0, ReaderNavigation.clampChapter(-1, 3))
        assertEquals(1, ReaderNavigation.clampChapter(1, 3))
        assertEquals(2, ReaderNavigation.clampChapter(99, 3))
    }

    @Test
    fun progressForChapterIncludesIntraChapterScroll() {
        assertEquals(0.0, ReaderNavigation.progressForChapter(0, 0), 0.0)
        assertEquals(0.0, ReaderNavigation.progressForChapter(0, 4), 0.0)
        assertEquals(0.375, ReaderNavigation.progressForChapter(1, 4, 0.5), 0.0)
        assertEquals(0.74975, ReaderNavigation.progressForChapter(2, 4, 2.0), 0.0)
    }

    @Test
    fun bottomOfTheLastChapterIsTheEndOfTheBook() {
        assertEquals(1.0, ReaderNavigation.progressForChapter(3, 4, 1.0), 0.0)
        assertEquals(1.0, ReaderNavigation.progressForChapter(3, 4, 2.0), 0.0)
        // Pixel rounding can leave a fully scrolled view just short of 1.
        assertEquals(1.0, ReaderNavigation.progressForChapter(3, 4, 0.996), 0.0)
        assertEquals(1.0, ReaderNavigation.progressForChapter(0, 1, 1.0), 0.0)
        // Part-way through the last chapter is not finished.
        assertEquals(0.9875, ReaderNavigation.progressForChapter(3, 4, 0.95), 1e-9)
        // The bottom of an earlier chapter is not the end of the book.
        assertEquals(0.74975, ReaderNavigation.progressForChapter(2, 4, 1.0), 0.0)
    }

    @Test
    fun aFinishedBookReopensAtTheEndAndStaysFinished() {
        val chapter = ReaderNavigation.chapterForProgress(1.0, 4)
        val scroll = ReaderNavigation.scrollFractionForProgress(1.0, chapter, 4)
        assertEquals(3, chapter)
        assertEquals(1.0, ReaderNavigation.progressForChapter(chapter, 4, scroll), 0.0)
    }

    @Test
    fun scrollFractionRestoresThePositionWithinAChapter() {
        assertEquals(0.5, ReaderNavigation.scrollFractionForProgress(0.375, 1, 4), 0.0)
        assertEquals(0.0, ReaderNavigation.scrollFractionForProgress(0.1, 2, 4), 0.0)
        assertEquals(0.999, ReaderNavigation.scrollFractionForProgress(1.0, 3, 4), 0.0)
        assertEquals(0.0, ReaderNavigation.scrollFractionForProgress(0.5, 0, 0), 0.0)
    }
}
