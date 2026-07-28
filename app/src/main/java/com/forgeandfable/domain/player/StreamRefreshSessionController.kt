package com.forgeandfable.domain.player

/**
 * Owns the one-shot stream refresh lifecycle independently of ExoPlayer.
 * Every explicit load creates a new generation; refresh reloads retain the generation and retry gate.
 */
internal class StreamRefreshSessionController {
    data class RefreshAttempt(
        val generation: Long,
        val descriptor: StreamRefreshDescriptor,
        val positionMs: Long,
    )

    private var generation = 0L
    private var descriptor: StreamRefreshDescriptor? = null
    private var retried = false

    fun beginExplicitLoad(refreshDescriptor: StreamRefreshDescriptor?): Long {
        generation += 1L
        descriptor = refreshDescriptor
        retried = false
        return generation
    }

    fun ownsGeneration(expectedGeneration: Long): Boolean = expectedGeneration == generation

    fun attachDescriptor(expectedGeneration: Long, refreshDescriptor: StreamRefreshDescriptor?): Boolean {
        if (!ownsGeneration(expectedGeneration)) return false
        descriptor = refreshDescriptor
        return true
    }

    fun canRefresh(): Boolean = descriptor != null && !retried

    fun beginRefresh(positionMs: Long): RefreshAttempt? {
        val ownedDescriptor = descriptor ?: return null
        if (retried) return null
        retried = true
        return RefreshAttempt(generation, ownedDescriptor, positionMs.coerceAtLeast(0L))
    }

    fun owns(attempt: RefreshAttempt): Boolean =
        attempt.generation == generation && attempt.descriptor == descriptor

    fun acceptRefreshReload(
        attempt: RefreshAttempt,
        refreshedDescriptor: StreamRefreshDescriptor?,
    ): Boolean {
        if (!owns(attempt)) return false
        descriptor = refreshedDescriptor ?: attempt.descriptor
        return true
    }

    fun currentGeneration(): Long = generation
}
