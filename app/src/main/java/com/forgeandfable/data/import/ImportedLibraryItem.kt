package com.forgeandfable.data.localimport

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
)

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
)
