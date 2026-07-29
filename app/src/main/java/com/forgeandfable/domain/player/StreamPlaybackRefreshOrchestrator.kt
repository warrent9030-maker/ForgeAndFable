package com.forgeandfable.domain.player

import androidx.media3.common.PlaybackException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Injectable production boundary owned by ForgePlayerManager for stream recovery. */
internal class PlayerRefreshBoundary(
    private val session: StreamRefreshSessionController,
    private val shouldRefresh: (PlaybackException) -> Boolean = {
        StreamPlaybackErrorPolicy.shouldRefresh(it, hasDescriptor = true, alreadyRetried = false)
    },
) {
    suspend fun recover(
        error: PlaybackException,
        currentPosition: () -> Long,
        resolve: suspend (StreamRefreshDescriptor) -> AudiobookStreamResult,
        loadPlaylistAndSeek: suspend (AudiobookStreamResult.Playable, Long, Long) -> Unit,
    ): Boolean {
        if (!shouldRefresh(error)) return false
        val attempt = session.claimRefresh(currentPosition()) ?: return false
        val refreshed = try {
            resolve(attempt.descriptor) as? AudiobookStreamResult.Playable
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        } ?: return true
        currentCoroutineContext().ensureActive()
        if (!session.owns(attempt) || refreshed.urls.isEmpty() || refreshed.urls.any(String::isBlank)) return true
        if (!session.acceptRefreshReload(attempt, refreshed.refreshDescriptor)) return true
        loadPlaylistAndSeek(refreshed, attempt.positionMs, attempt.generation)
        return true
    }

    suspend fun recover(
        error: PlaybackException,
        currentBookPosition: () -> Long,
        refresh: suspend (StreamRefreshDescriptor) -> AudiobookStreamResult,
        loadAndSeek: suspend (AudiobookStreamResult.Playable, Long, Long) -> Unit,
        playWhenReady: Boolean,
    ): Boolean = recover(error, currentBookPosition, refresh, loadAndSeek)
}

/** Compatibility name for focused tests; production uses [PlayerRefreshBoundary]. */
internal typealias StreamPlaybackRefreshOrchestrator = PlayerRefreshBoundary
