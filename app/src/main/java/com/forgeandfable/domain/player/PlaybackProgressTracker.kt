package com.forgeandfable.domain.player

import android.util.Log
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.security.SensitiveDataRedactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackProgressTracker @Inject constructor(
    private val playerManager: ForgePlayerManager,
    private val libraryRepository: LibraryRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var periodicSaveJob: Job? = null
    private var collectorJob: Job? = null
    private var lastSavedItemId: Long? = null
    private var lastSavedPositionMs: Long = -1L
    private var lastCheckpointItemId: Long? = null
    private var lastCheckpointPositionMs: Long? = null

    fun start() {
        if (collectorJob?.isActive == true) return
        collectorJob = scope.launch {
            var wasPlaying = false
            var openedItemId: Long? = null
            playerManager.playbackState.collectLatest { state ->
                val itemId = state.libraryItemId
                val playing = state.isPlaying && itemId != null
                // "Recently opened" is a lifecycle event, not a position: mark it
                // when a book starts or resumes, and again when playback pauses or
                // stops. The library is sorted by `lastOpenedAt`, so marking it on
                // every ten-second tick re-sorted the whole grid during playback.
                val markOpenedFor = when {
                    playing && (!wasPlaying || itemId != openedItemId) -> itemId
                    !playing && wasPlaying -> openedItemId
                    else -> null
                }
                wasPlaying = playing
                if (itemId != null) openedItemId = itemId
                markOpenedFor?.let { id ->
                    // Launched rather than awaited so a newer playback state cannot
                    // cancel this write mid-flight through `collectLatest`.
                    scope.launch { libraryRepository.markOpened(id) }
                }
                if (playing) {
                    startPeriodicSaving()
                } else {
                    periodicSaveJob?.cancel()
                    save(state)
                }
            }
        }
    }

    private fun startPeriodicSaving() {
        if (periodicSaveJob?.isActive == true) return
        periodicSaveJob = scope.launch {
            while (true) {
                delay(10_000L)
                save(playerManager.playbackState.value)
            }
        }
    }

    private suspend fun save(state: PlaybackState) {
        val itemId = state.libraryItemId ?: return
        if (state.durationMs <= 0L || state.positionMs < 0L) return
        if (itemId == lastSavedItemId && state.positionMs == lastSavedPositionMs) return
        val fraction = (state.positionMs.toDouble() / state.durationMs).coerceIn(0.0, 1.0)
        val now = System.currentTimeMillis()
        try {
            // Nothing to save against once the book has been removed; writing
            // would fail the progress and checkpoint foreign keys.
            if (libraryRepository.getById(itemId) == null) return
            libraryRepository.saveProgress(itemId, fraction, state.positionMs)
            playerManager.updatePersistedPosition(itemId, state.positionMs, now)
            if (ListeningPositionRecoveryPolicy.shouldRecord(
                    lastCheckpointItemId,
                    lastCheckpointPositionMs,
                    itemId,
                    state.positionMs,
                    state.durationMs,
                )
            ) {
                libraryRepository.saveListeningPositionCheckpoint(itemId, state.positionMs, state.durationMs, now)
                lastCheckpointItemId = itemId
                lastCheckpointPositionMs = state.positionMs
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            // A removal can still land between the check and the write. Losing
            // one save is fine; taking down the process, or this collector, is not.
            Log.w(TAG, "Skipped progress save for item $itemId: ${SensitiveDataRedactor.describeError(error)}")
            return
        }
        lastSavedItemId = itemId
        lastSavedPositionMs = state.positionMs
    }

    private companion object {
        const val TAG = "PlaybackProgressTracker"
    }
}
