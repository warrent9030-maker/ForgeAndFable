package com.forgeandfable.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfPagingTest {
    @Test
    fun clampPageKeepsPageInsideOneBasedRange() {
        assertEquals(1, PdfPaging.clampPage(-10, 10))
        assertEquals(1, PdfPaging.clampPage(0, 10))
        assertEquals(5, PdfPaging.clampPage(5, 10))
        assertEquals(10, PdfPaging.clampPage(11, 10))
    }

    @Test
    fun normalizedProgressUsesCurrentPageAndTotalPageCount() {
        assertEquals(0.0, PdfPaging.normalizedProgress(1, 0), 0.0)
        assertEquals(0.25, PdfPaging.normalizedProgress(1, 4), 0.0)
        assertEquals(1.0, PdfPaging.normalizedProgress(99, 4), 0.0)
    }

    @Test
    fun threeNextTapsBeforeTheFirstRenderMoveThreePages() {
        // WAR-49: currentPage only changes once a render lands, so each tap
        // must step from the page already requested.
        val current = 10
        var pending: Int? = null
        repeat(3) { pending = PdfPaging.stepTarget(current, pending, delta = 1, totalPages = 173) }
        assertEquals(13, pending)
    }

    @Test
    fun stepsStartFromTheVisiblePageWhenNothingIsPending() {
        assertEquals(11, PdfPaging.stepTarget(currentPage = 10, pendingPage = null, delta = 1, totalPages = 173))
        assertEquals(9, PdfPaging.stepTarget(currentPage = 10, pendingPage = null, delta = -1, totalPages = 173))
    }

    @Test
    fun steppingStopsAtTheEnds() {
        assertEquals(173, PdfPaging.stepTarget(currentPage = 172, pendingPage = 173, delta = 1, totalPages = 173))
        assertEquals(1, PdfPaging.stepTarget(currentPage = 2, pendingPage = 1, delta = -1, totalPages = 173))
    }
}
