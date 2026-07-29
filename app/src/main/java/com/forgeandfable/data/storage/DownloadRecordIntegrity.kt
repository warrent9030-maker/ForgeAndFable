package com.forgeandfable.data.storage

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.model.DownloadStatus

enum class DownloadRecordFileState {
    COMPLETE,
    PARTIAL,
    MISSING,
    EMPTY_PATHS,
}

data class DownloadRecordFileCheck(
    val state: DownloadRecordFileState,
    val expectedFileCount: Int,
    val existingFileCount: Int,
) {
    val missingFileCount: Int
        get() = expectedFileCount - existingFileCount

    val needsRepair: Boolean
        get() = state != DownloadRecordFileState.COMPLETE
}

/** Pure classification; callers supply the filesystem result for each normalized path. */
fun classifyDownloadRecordFiles(
    localFilePath: String?,
    localPartPaths: List<String>,
    fileExists: (String) -> Boolean,
): DownloadRecordFileCheck {
    val paths = (listOfNotNull(localFilePath) + localPartPaths)
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()
    if (paths.isEmpty()) {
        return DownloadRecordFileCheck(
            state = DownloadRecordFileState.EMPTY_PATHS,
            expectedFileCount = 0,
            existingFileCount = 0,
        )
    }

    val existingCount = paths.count(fileExists)
    val state = when (existingCount) {
        paths.size -> DownloadRecordFileState.COMPLETE
        0 -> DownloadRecordFileState.MISSING
        else -> DownloadRecordFileState.PARTIAL
    }
    return DownloadRecordFileCheck(
        state = state,
        expectedFileCount = paths.size,
        existingFileCount = existingCount,
    )
}

/** Retains library identity, descriptive metadata, and progress (stored separately). */
fun LibraryItemEntity.withDownloadMetadataReset(): LibraryItemEntity = copy(
    localFilePath = null,
    localPartPaths = null,
    localPartDurationsMs = null,
    torBoxAudioParts = DebridAudioParts.decode(torBoxAudioParts)
        .map { it.copy(localPath = null) }
        .takeIf { it.isNotEmpty() }
        ?.let(DebridAudioParts::encode),
    downloadStatus = DownloadStatus.NONE,
    downloadError = null,
    retryCount = 0,
)
