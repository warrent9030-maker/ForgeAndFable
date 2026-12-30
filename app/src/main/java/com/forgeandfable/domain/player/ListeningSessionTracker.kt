package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.ListeningSessionEntity

class ListeningSessionTracker(
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val minDurationMs: Long = 5_000L,
) {
    private var activeItemId: Long? = null
    private var startedAtMs: Long = 0L

    @Synchronized
    fun onPlayStarted(libraryItemId: Long): ListeningSessionEntity? {
        if (activeItemId == libraryItemId) return null
        val completed = flush()
        activeItemId = libraryItemId
        startedAtMs = nowMs()
        return completed
    }

    @Synchronized
    fun flush(): ListeningSessionEntity? {
        val itemId = activeItemId
        val start = startedAtMs
        activeItemId = null
        startedAtMs = 0L
        if (itemId == null || start <= 0L) return null
        val durationMs = nowMs() - start
        if (durationMs < minDurationMs) return null
        return ListeningSessionEntity(
            libraryItemId = itemId,
            startedAt = start,
            durationMs = durationMs,
        )
    }
}
