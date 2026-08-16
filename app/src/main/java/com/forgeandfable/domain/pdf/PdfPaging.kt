package com.forgeandfable.domain.pdf

import kotlin.math.ceil

object PdfPaging {
    fun clampPage(page: Int, totalPages: Int): Int =
        page.coerceIn(1, totalPages.coerceAtLeast(1))

    fun normalizedProgress(page: Int, totalPages: Int): Double {
        if (totalPages <= 0) return 0.0
        return (clampPage(page, totalPages).toDouble() / totalPages).coerceIn(0.0, 1.0)
    }

    /**
     * Inverse of [normalizedProgress]: the page a bare 0…1 fraction lands on.
     *
     * Used when the stored position was mirrored from a linked edition, whose
     * writer may not have known this document's page count.
     */
    fun pageForProgress(progress: Double, totalPages: Int): Int {
        if (totalPages <= 0) return 1
        val page = ceil(progress.coerceIn(0.0, 1.0) * totalPages).toInt()
        return clampPage(page, totalPages)
    }
}
