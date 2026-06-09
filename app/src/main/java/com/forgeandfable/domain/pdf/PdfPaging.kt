package com.forgeandfable.domain.pdf

object PdfPaging {
    fun clampPage(page: Int, totalPages: Int): Int =
        page.coerceIn(1, totalPages.coerceAtLeast(1))

    fun normalizedProgress(page: Int, totalPages: Int): Double {
        if (totalPages <= 0) return 0.0
        return (clampPage(page, totalPages).toDouble() / totalPages).coerceIn(0.0, 1.0)
    }
}
