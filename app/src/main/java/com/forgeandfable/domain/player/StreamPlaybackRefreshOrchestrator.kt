package com.forgeandfable.domain.player

import androidx.media3.common.PlaybackException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Coordinates one expiry recovery without coupling the policy/session to ExoPlayer. */
internal class StreamPlaybackRefreshOrchestrator(
    private val session: StreamRefreshSessionController,
) {
    suspend fun recover(
        error: PlaybackException,
        currentBookPosition: () -> Long,
        refresh: suspend (StreamRefreshDescriptor) -> AudiobookStreamResult,
        loadAndSeek: suspend (AudiobookStreamResult.Playable, Long, Long) -> Unit,
        playWhenReady: Boolean,
    ): Boolean {
        if (!StreamPlaybackErrorPolicy.shouldRefresh(error, true, false)) return false
        val attempt = session.claimRefresh(currentBookPosition()) ?: return false
        val refreshed = try {
            refresh(attempt.descriptor) as? AudiobookStreamResult.Playable
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        } ?: return true
        currentCoroutineContext().ensureActive()
        if (!session.owns(attempt) || refreshed.urls.isEmpty() || refreshed.urls.any(String::isBlank)) return true
        if (!session.acceptRefreshReload(attempt, refreshed.refreshDescriptor)) return true
        loadAndSeek(refreshed, attempt.positionMs, attempt.generation)
        return true
    }
}
