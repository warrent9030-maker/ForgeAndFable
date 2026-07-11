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
        assertEquals(0.99975, ReaderNavigation.progressForChapter(3, 4, 2.0), 0.0)
    }

    @Test
    fun scrollFractionRestoresThePositionWithinAChapter() {
        assertEquals(0.5, ReaderNavigation.scrollFractionForProgress(0.375, 1, 4), 0.0)
        assertEquals(0.0, ReaderNavigation.scrollFractionForProgress(0.1, 2, 4), 0.0)
        assertEquals(0.999, ReaderNavigation.scrollFractionForProgress(1.0, 3, 4), 0.0)
        assertEquals(0.0, ReaderNavigation.scrollFractionForProgress(0.5, 0, 0), 0.0)
    }
}
