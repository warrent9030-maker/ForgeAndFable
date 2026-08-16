package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.repository.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns the linked-edition features on the book detail screen: tracking the
 * other editions of the loaded work and their positions, and the picker used
 * to link or unlink them. Edition links are rows pointing at rows, so the
 * controller only acts once [observe] has been given a saved item id.
 */
internal class BookDetailLinkedEditionController(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<BookDetailUiState>,
    private val libraryRepository: LibraryRepository,
) {
    private var job: Job? = null
    private var itemId: Long? = null

    /**
     * Track the other editions of [itemId] and how far each one has got, so the
     * screen can offer to pick up in the other format at the equivalent point.
     */
    fun observe(itemId: Long) {
        this.itemId = itemId
        job?.cancel()
        job = scope.launch {
            libraryRepository.observeLinkedEditions(itemId).collect { editions ->
                val withProgress = editions.map { edition ->
                    LinkedEdition(
                        item = edition,
                        progress = libraryRepository.getProgress(edition.id)
                            ?.progress?.toFloat()?.coerceIn(0f, 1f) ?: 0f,
                    )
                }
                uiState.update { it.copy(linkedEditions = withProgress) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        itemId = null
    }

    fun openPicker() {
        val loadedItemId = itemId ?: return
        scope.launch {
            val candidates = libraryRepository.editionLinkCandidates(loadedItemId)
            uiState.update { it.copy(editionCandidates = candidates, isEditionPickerOpen = true) }
        }
    }

    fun dismissPicker() {
        uiState.update { it.copy(isEditionPickerOpen = false, editionCandidates = emptyList()) }
    }

    fun link(otherItemId: Long) {
        val loadedItemId = itemId ?: return
        scope.launch {
            libraryRepository.linkEditions(loadedItemId, otherItemId)
            uiState.update {
                it.copy(
                    isEditionPickerOpen = false,
                    editionCandidates = emptyList(),
                    sourceActionMessage = "Editions linked — position will stay in sync",
                )
            }
        }
    }

    fun unlink(otherItemId: Long) {
        scope.launch {
            libraryRepository.unlinkEdition(otherItemId)
            uiState.update { it.copy(sourceActionMessage = "Edition unlinked") }
        }
    }
}
