package com.forgeandfable.domain.model

/**
 * Unified playback / reading progress for a single library item.
 * Drives the mini-player, resume behaviour, and sync.
 */
data class Progress(
    val id: Long = 0L,
    val libraryItemId: Long,
    val progress: Double = 0.0,         // 0.0 … 1.0
    val currentChapter: String? = null,
    val chapterIndex: Int = 0,
    val currentPage: Int = 0,
    val positionMs: Long = 0L,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val isCompleted: Boolean = false,
)
