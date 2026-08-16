package com.forgeandfable.ui.screens.detail

import android.net.Uri
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.storage.ArtworkStore
import com.forgeandfable.domain.metadata.ArtworkCandidates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Drives the metadata editor dialog on the book detail screen: opening the
 * form from the loaded item, accepting draft edits, importing device-picked
 * artwork into managed storage, and persisting the final save. [onMetadataSaved]
 * lets the ViewModel re-run the source search against the updated metadata.
 */
internal class BookDetailMetadataEditor(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<BookDetailUiState>,
    private val artworkStore: ArtworkStore,
    private val libraryRepository: LibraryRepository,
    private val onMetadataSaved: suspend (LibraryItemEntity) -> Unit,
) {
    fun open() {
        val item = uiState.value.item ?: return
        uiState.update { it.copy(
            metadataEditForm = MetadataEditMapper.fromItem(item),
            metadataEditError = null,
        ) }
    }

    fun dismiss() {
        if (uiState.value.isSavingMetadata) return
        val imported = uiState.value.metadataImportedArtwork
        uiState.update { it.copy(
            metadataEditForm = null,
            metadataEditError = null,
            metadataImportedArtwork = emptyList(),
        ) }
        // Cancelling discards the picks, so the copies they made must go too.
        pruneImportedArtwork(imported, keep = uiState.value.item?.coverUrl)
    }

    /**
     * Copies a picked image into managed storage and selects it in the open
     * editor. The draft is only updated if the editor is still open by the time
     * the copy finishes, so a dismissal mid-import does not resurrect the dialog.
     */
    fun pickArtwork(uri: Uri) {
        val itemId = uiState.value.item?.id ?: return
        if (uiState.value.metadataEditForm == null) return

        scope.launch {
            uiState.update { it.copy(isImportingArtwork = true) }
            val imported = artworkStore.import(itemId, uri)
            if (imported == null) {
                uiState.update { it.copy(
                    isImportingArtwork = false,
                    metadataEditError = "That image could not be read, or is larger than 8 MB.",
                ) }
                return@launch
            }
            uiState.update { current ->
                val openForm = current.metadataEditForm
                    ?: return@update current.copy(isImportingArtwork = false)
                current.copy(
                    metadataEditForm = openForm.copy(coverUrl = imported),
                    metadataEditError = null,
                    metadataImportedArtwork = current.metadataImportedArtwork + imported,
                    isImportingArtwork = false,
                )
            }
            if (uiState.value.metadataEditForm?.coverUrl != imported) {
                artworkStore.deleteLocal(imported)
            }
        }
    }

    /**
     * Deletes every imported cover in [candidates] except [keep], which is the
     * one the item ended up pointing at. Remote URLs are ignored by the store,
     * so passing a provider cover as [keep] is safe.
     */
    private fun pruneImportedArtwork(candidates: List<String>, keep: String?) {
        val doomed = candidates.filter { it != keep }
        if (doomed.isEmpty()) return
        scope.launch {
            doomed.forEach { artworkStore.deleteLocal(it) }
        }
    }

    fun updateDraft(form: MetadataEditForm) {
        uiState.update { it.copy(
            metadataEditForm = form,
            metadataEditError = null,
        ) }
    }

    fun save() {
        val form = uiState.value.metadataEditForm ?: return
        val validation = MetadataEditMapper.validate(form)
        val metadata = validation.metadata
        if (metadata == null) {
            uiState.update { it.copy(metadataEditError = validation.error) }
            return
        }

        scope.launch {
            val currentItem = uiState.value.item ?: return@launch
            uiState.update { it.copy(
                isSavingMetadata = true,
                metadataEditError = null,
            ) }

            val updated = currentItem.copy(
                title = metadata.title,
                author = metadata.author,
                narrator = metadata.narrator,
                language = metadata.language,
                abridged = metadata.abridged,
                edition = metadata.edition,
                description = metadata.description,
                seriesName = metadata.seriesName,
                seriesNumber = metadata.seriesNumber,
                releaseDate = metadata.releaseDate,
                coverUrl = metadata.coverUrl,
            )

            if (updated.id > 0L) {
                libraryRepository.updateMetadata(
                    id = updated.id,
                    title = updated.title,
                    author = updated.author,
                    description = updated.description,
                    narrator = updated.narrator,
                    language = updated.language,
                    abridged = updated.abridged,
                    edition = updated.edition,
                    releaseDate = updated.releaseDate,
                    coverUrl = updated.coverUrl,
                    seriesName = updated.seriesName,
                    seriesNumber = updated.seriesNumber,
                )
            }

            // Every local copy made in this editor session except the one now on
            // the item, plus the item's previous local cover if it was replaced.
            val importedArtwork = uiState.value.metadataImportedArtwork
            val supersededArtwork = currentItem.coverUrl
                ?.takeIf { ArtworkCandidates.isLocal(it) && it != updated.coverUrl }

            uiState.update { it.copy(
                item = updated,
                metadataEditForm = null,
                metadataEditError = null,
                metadataImportedArtwork = emptyList(),
                isSavingMetadata = false,
            ) }
            pruneImportedArtwork(
                importedArtwork + listOfNotNull(supersededArtwork),
                keep = updated.coverUrl,
            )
            onMetadataSaved(updated)
        }
    }
}
