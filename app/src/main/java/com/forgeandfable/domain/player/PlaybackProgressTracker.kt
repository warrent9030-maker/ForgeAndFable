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
            playerManager.playbackState.collectLatest { state ->
                if (state.isPlaying && state.libraryItemId != null) {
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
