package com.forgeandfable.ui.model

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus

fun LibraryItemEntity.isSavedInLibrary(): Boolean = id > 0L

fun LibraryItemEntity.isDownloadedToDevice(): Boolean =
    !localFilePath.isNullOrBlank() || downloadStatus == DownloadStatus.DOWNLOADED

fun LibraryItemEntity.libraryActionLabel(): String =
    if (isSavedInLibrary()) "In Library" else "Add to Library"

fun LibraryItemEntity.downloadStateLabel(progress: Float? = null): String =
    when {
        isDownloadedToDevice() -> "Downloaded"
        downloadStatus == DownloadStatus.DOWNLOADING && progress != null ->
            "Downloading ${progress.formatPercent()}"
        downloadStatus == DownloadStatus.DOWNLOADING -> "Downloading"
        downloadStatus == DownloadStatus.READY -> "Ready to download"
        downloadStatus == DownloadStatus.WAITING ||
            downloadStatus == DownloadStatus.QUEUED -> "Waiting"
        downloadStatus == DownloadStatus.FAILED -> "Download failed"
        else -> "Not downloaded"
    }

fun LibraryItemEntity.libraryGridDownloadBadgeLabel(): String =
    when {
        isDownloadedToDevice() -> "Downloaded"
        downloadStatus == DownloadStatus.DOWNLOADING -> "Downloading"
        downloadStatus == DownloadStatus.READY -> "Ready"
        downloadStatus == DownloadStatus.WAITING ||
            downloadStatus == DownloadStatus.QUEUED -> "Waiting"
        downloadStatus == DownloadStatus.FAILED -> "Download failed"
        else -> "Not downloaded"
    }

private fun Float.formatPercent(): String =
    "${(coerceIn(0f, 1f) * 100).toInt()}%"
