package com.forgeandfable.domain.player

import com.forgeandfable.data.repository.LibraryRepository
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
    private var lastSavedPositionMs: Long = -1L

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
        if (state.positionMs == lastSavedPositionMs) return
        val fraction = (state.positionMs.toDouble() / state.durationMs).coerceIn(0.0, 1.0)
        libraryRepository.saveProgress(itemId, fraction, state.positionMs)
        lastSavedPositionMs = state.positionMs
    }
}
