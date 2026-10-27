package com.forgeandfable.data.download

import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.EbookFormatPreference

data class DownloadContentCandidate(
    val id: Int,
    val mediaType: MediaType,
    val format: MediaFormat = MediaFormat.UNKNOWN,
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

        // The same ebook shipped as EPUB plus AZW3/MOBI is one book, not a
        // choice to put to the reader: take the EPUB.
        val preferred = if (requestedMediaType == MediaType.EBOOK) {
            EbookFormatPreference.preferEpub(compatible) { it.format }
        } else {
            compatible
        }
        return when {
            preferred.isEmpty() -> DownloadContentSelection.Incompatible
            requestedMediaType == MediaType.AUDIOBOOK && preferred.size >= 2 ->
                DownloadContentSelection.GroupedAudio(preferred.map { it.id })
            preferred.size == 1 -> DownloadContentSelection.Single(preferred.single().id)
            else -> DownloadContentSelection.Choose(preferred.map { it.id })
        }
    }

    fun mismatchMessage(requestedMediaType: MediaType): String = when (requestedMediaType) {
        MediaType.AUDIOBOOK -> "This version contains a PDF/ebook, not playable audiobook audio. Choose another version."
        MediaType.EBOOK -> "This version contains audiobook audio, not an ebook. Choose another version."
    }
}
