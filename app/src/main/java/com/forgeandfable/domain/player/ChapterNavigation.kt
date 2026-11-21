package com.forgeandfable.domain.player

internal object ChapterNavigation {
    private const val RESTART_THRESHOLD_MS = 5_000L

    fun previousChapterStartMs(chapters: List<PlayerChapter>, positionMs: Long): Long? {
        if (chapters.isEmpty()) return null
        val currentIndex = chapters.indexOfLast { it.startMs <= positionMs }
        return chapters.getOrNull(currentIndex - 1)?.startMs ?: 0L
    }

    fun previousStartMs(chapters: List<PlayerChapter>, positionMs: Long): Long? {
        if (chapters.isEmpty()) return null
        val currentIndex = chapters.indexOfLast { it.startMs <= positionMs }
        if (currentIndex < 0) return 0L
        val targetIndex = if (positionMs - chapters[currentIndex].startMs > RESTART_THRESHOLD_MS) {
            currentIndex
        } else {
            currentIndex - 1
        }
        return chapters.getOrNull(targetIndex)?.startMs ?: 0L
    }
}
