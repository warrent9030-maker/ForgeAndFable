package com.forgeandfable.domain.player

import androidx.media3.common.PlaybackException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class PlayerRecoveryLoadRequest(
    val playable: AudiobookStreamResult.Playable,
    val positionMs: Long,
    val generation: Long,
    val playWhenReady: Boolean,
)

internal interface PlayerErrorRecoveryPort {
    fun currentBookPositionMs(): Long
    suspend fun resolve(descriptor: StreamRefreshDescriptor): AudiobookStreamResult
    suspend fun load(request: PlayerRecoveryLoadRequest)
}

internal enum class PlaybackRecoveryOutcome { RECOVERED, FAILED, SUPERSEDED, NOT_ELIGIBLE }

/** Exact stream-error recovery controller owned and invoked by [ForgePlayerManager]. */
internal class ForgePlayerErrorRecoveryController(
    private val session: StreamRefreshSessionController,
    private val port: PlayerErrorRecoveryPort,
    private val shouldRefresh: (PlaybackException) -> Boolean = {
        StreamPlaybackErrorPolicy.shouldRefresh(it, hasDescriptor = true, alreadyRetried = false)
    },
) {
    fun beginExplicitLoad(descriptor: StreamRefreshDescriptor?): Long = session.beginExplicitLoad(descriptor)

    suspend fun recover(error: PlaybackException, playWhenReady: Boolean): PlaybackRecoveryOutcome {
        if (!shouldRefresh(error)) return PlaybackRecoveryOutcome.NOT_ELIGIBLE
        val attempt = session.claimRefresh(port.currentBookPositionMs()) ?: return PlaybackRecoveryOutcome.NOT_ELIGIBLE
        val refreshed = try {
            port.resolve(attempt.descriptor) as? AudiobookStreamResult.Playable
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        } ?: return if (session.owns(attempt)) PlaybackRecoveryOutcome.FAILED else PlaybackRecoveryOutcome.SUPERSEDED
        currentCoroutineContext().ensureActive()
        if (!session.owns(attempt)) return PlaybackRecoveryOutcome.SUPERSEDED
        if (refreshed.urls.isEmpty() || refreshed.urls.any(String::isBlank)) return PlaybackRecoveryOutcome.FAILED
        if (!session.acceptRefreshReload(attempt, refreshed.refreshDescriptor)) return PlaybackRecoveryOutcome.SUPERSEDED
        port.load(
            PlayerRecoveryLoadRequest(
                playable = refreshed,
                positionMs = attempt.positionMs,
                generation = attempt.generation,
                playWhenReady = playWhenReady,
            ),
        )
        return PlaybackRecoveryOutcome.RECOVERED
    }
}
