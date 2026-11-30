package com.forgeandfable.data.localimport

import com.forgeandfable.data.metadata.AudioFileMetadata
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType

data class ImportedLibraryItem(
    val title: String,
    val author: String,
    val mediaType: MediaType,
    val format: MediaFormat,
    val copiedPaths: List<String>,
    val sizeBytes: Long,
    val sourceId: String,
    val warnings: List<String> = emptyList(),
    /** Per-file metadata, parallel to [copiedPaths]: audio tags, or an ebook's own title and author. */
    val perFileMetadata: List<AudioFileMetadata> = emptyList(),
    /** Tag-derived title from the first part, if any; used to override filename parsing. */
    val tagTitle: String? = null,
    /** Tag-derived author from the first part, if any. */
    val tagAuthor: String? = null,
    /** `file://` URL of the embedded cover saved on import, if the file had one. */
    val coverUrl: String? = null,
) {
    /** Sum of per-file durations in ms. 0 when no metadata was read. */
    val totalDurationMs: Long
        get() = perFileMetadata.sumOf { it.durationMs.coerceAtLeast(0L) }
}

data class LocalFileImportResult(
    val items: List<ImportedLibraryItem>,
    val failures: List<String>,
)

internal data class CopiedLocalFile(
    val displayName: String,
    val copiedPath: String,
    val sizeBytes: Long,
    val sha256: String,
    val mediaType: MediaType,
    val format: MediaFormat,
    val warnings: List<String> = emptyList(),
    val metadata: AudioFileMetadata? = null,
)
