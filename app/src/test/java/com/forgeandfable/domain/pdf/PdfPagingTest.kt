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
}
