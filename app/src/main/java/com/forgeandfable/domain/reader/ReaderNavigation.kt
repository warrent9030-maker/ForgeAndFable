package com.forgeandfable.domain.reader

object ReaderNavigation {
    fun clampChapter(index: Int, totalChapters: Int): Int =
        index.coerceIn(0, (totalChapters - 1).coerceAtLeast(0))

    fun progressForChapter(
        chapterIndex: Int,
        totalChapters: Int,
        scrollFraction: Double = 0.0,
    ): Double {
        if (totalChapters <= 0) return 0.0
        val clampedChapter = clampChapter(chapterIndex, totalChapters)
        val clampedScroll = scrollFraction.coerceIn(0.0, 0.999)
        return ((clampedChapter + clampedScroll) / totalChapters).coerceIn(0.0, 1.0)
    }

    /**
     * Inverse of [progressForChapter]: which chapter a bare 0…1 fraction lands in.
     *
     * Used when the stored position was mirrored from a linked edition, where
     * the fraction is meaningful but the chapter index was written by a writer
     * that did not know this book's spine length.
     */
    fun chapterForProgress(progress: Double, totalChapters: Int): Int {
        if (totalChapters <= 0) return 0
        val scaled = (progress.coerceIn(0.0, 1.0) * totalChapters).toInt()
        return clampChapter(scaled, totalChapters)
    }

    fun scrollFractionForProgress(
        progress: Double,
        chapterIndex: Int,
        totalChapters: Int,
    ): Double {
        if (totalChapters <= 0) return 0.0
        val clampedChapter = clampChapter(chapterIndex, totalChapters)
        return (progress.coerceIn(0.0, 1.0) * totalChapters - clampedChapter)
            .coerceIn(0.0, 0.999)
    }
}
