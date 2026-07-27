package com.forgeandfable.data.download

import com.forgeandfable.domain.model.MediaType

data class DownloadContentCandidate(
    val id: Int,
    val mediaType: MediaType,
)

sealed interface DownloadContentSelection {
    data class Single(val fileId: Int) : DownloadContentSelection
    data class GroupedAudio(val fileIds: List<Int>) : DownloadContentSelection
    data class Choose(val fileIds: List<Int>) : DownloadContentSelection
    data object Incompatible : DownloadContentSelection
}

/** Keeps provider contents aligned with what the user asked to acquire. */
object DownloadContentSelectionPolicy {
    fun select(
        requestedMediaType: MediaType,
        files: List<DownloadContentCandidate>,
        selectedFileId: Int? = null,
    ): DownloadContentSelection {
        val compatible = files.filter { it.mediaType == requestedMediaType }
        selectedFileId
            ?.let { id -> compatible.firstOrNull { it.id == id } }
            ?.let { return DownloadContentSelection.Single(it.id) }

        return when {
            compatible.isEmpty() -> DownloadContentSelection.Incompatible
            requestedMediaType == MediaType.AUDIOBOOK && compatible.size >= 2 ->
                DownloadContentSelection.GroupedAudio(compatible.map { it.id })
            compatible.size == 1 -> DownloadContentSelection.Single(compatible.single().id)
            else -> DownloadContentSelection.Choose(compatible.map { it.id })
        }
    }

    fun mismatchMessage(requestedMediaType: MediaType): String = when (requestedMediaType) {
        MediaType.AUDIOBOOK -> "This version contains a PDF/ebook, not playable audiobook audio. Choose another version."
        MediaType.EBOOK -> "This version contains audiobook audio, not an ebook. Choose another version."
    }
}
