package com.forgeandfable.domain.player

import com.forgeandfable.data.repository.BookTimeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

internal object RefreshPlaybackTimeline {
    fun captureBookPosition(mediaItemIndex: Int, positionInItemMs: Long, partDurationsMs: List<Long>): Long =
        BookTimeline.bookPositionMs(mediaItemIndex, positionInItemMs.coerceAtLeast(0L), partDurationsMs)

    fun resolveSeek(bookPositionMs: Long, partDurationsMs: List<Long>): Pair<Int, Long> =
        if (partDurationsMs.isEmpty()) 0 to bookPositionMs.coerceAtLeast(0L)
        else BookTimeline.resolvePosition(bookPositionMs.coerceAtLeast(0L), partDurationsMs)
}

internal object RemotePlaybackRestoreResolver {
    suspend fun resolve(
        descriptor: StreamRefreshDescriptor,
        handler: suspend (StreamRefreshDescriptor) -> AudiobookStreamResult,
    ): AudiobookStreamResult.Playable? = try {
        handler(descriptor) as? AudiobookStreamResult.Playable
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }
}

internal class StreamRefreshJobOwner {
    private var job: Job? = null
    private var cancellationRequested = false

    @Synchronized fun replace(refreshJob: Job) {
        job?.cancel()
        job = refreshJob
        if (cancellationRequested) {
            refreshJob.cancel()
            job = null
        }
    }

    @Synchronized fun cancelForExplicitLoad() {
        cancellationRequested = true
        job?.cancel()
        job = null
    }

    @Synchronized fun beginRefreshRegistration() {
        cancellationRequested = false
    }
}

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

    @Synchronized
    fun beginExplicitLoad(refreshDescriptor: StreamRefreshDescriptor?): Long {
        generation += 1L
        descriptor = refreshDescriptor
        retried = false
        return generation
    }

    @Synchronized
    fun ownsGeneration(expectedGeneration: Long): Boolean = expectedGeneration == generation

    @Synchronized
    fun attachDescriptor(expectedGeneration: Long, refreshDescriptor: StreamRefreshDescriptor?): Boolean {
        if (!ownsGeneration(expectedGeneration)) return false
        descriptor = refreshDescriptor
        return true
    }

    /** Atomically claims the one permitted refresh for the current generation. */
    @Synchronized
    fun claimRefresh(positionMs: Long): RefreshAttempt? {
        val ownedDescriptor = descriptor ?: return null
        if (retried) return null
        retried = true
        return RefreshAttempt(generation, ownedDescriptor, positionMs.coerceAtLeast(0L))
    }

    @Synchronized
    fun owns(attempt: RefreshAttempt): Boolean =
        attempt.generation == generation && attempt.descriptor == descriptor

    @Synchronized
    fun acceptRefreshReload(
        attempt: RefreshAttempt,
        refreshedDescriptor: StreamRefreshDescriptor?,
    ): Boolean {
        if (!owns(attempt)) return false
        descriptor = refreshedDescriptor ?: attempt.descriptor
        return true
    }

    @Synchronized
    fun currentDescriptor(): StreamRefreshDescriptor? = descriptor

    @Synchronized
    fun currentGeneration(): Long = generation
}
