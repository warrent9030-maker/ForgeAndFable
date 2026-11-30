package com.forgeandfable.domain.download

import com.forgeandfable.data.download.DownloadRemovalPolicy
import com.forgeandfable.data.download.DownloadRemovalPreferences
import com.forgeandfable.data.download.DownloadRemover
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.player.ForgePlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Remove downloads when finished": when a book is first marked finished and
 * the setting is on, its app-managed debrid download is removed. Imports and
 * running transfers are left alone by [DownloadRemover] itself.
 */
@Singleton
class FinishedDownloadCleaner @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val remover: DownloadRemover,
    private val preferences: DownloadRemovalPreferences,
    private val playerManager: ForgePlayerManager,
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            libraryRepository.finishedItems.collect { itemId ->
                if (!preferences.removeWhenFinished) return@collect
                launch {
                    // A book is marked finished just before its last seconds
                    // play out; wait until the player has let go of it.
                    playerManager.playbackState.first { it.libraryItemId != itemId || !it.isPlaying }
                    val item = libraryRepository.getById(itemId) ?: return@launch
                    if (DownloadRemovalPolicy.shouldAutoRemove(preferences.removeWhenFinished, item)) {
                        remover.remove(itemId)
                    }
                }
            }
        }
    }
}
