package com.forgeandfable.domain.player

object ListeningPositionRecoveryPolicy {
    const val MAX_ENTRIES_PER_ITEM = 20
    const val MIN_CHECKPOINT_DELTA_MS = 30_000L

    fun shouldRecord(
        previousItemId: Long?,
        previousPositionMs: Long?,
        itemId: Long,
        positionMs: Long,
        durationMs: Long,
    ): Boolean {
        if (positionMs < 0L || durationMs <= 0L || positionMs > durationMs) return false
        if (previousItemId != itemId || previousPositionMs == null) return true
        return kotlin.math.abs(positionMs - previousPositionMs) >= MIN_CHECKPOINT_DELTA_MS
    }
}
