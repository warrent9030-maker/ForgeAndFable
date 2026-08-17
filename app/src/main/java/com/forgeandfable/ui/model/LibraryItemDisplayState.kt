package com.forgeandfable.ui.model

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus

fun LibraryItemEntity.isSavedInLibrary(): Boolean = id > 0L

fun LibraryItemEntity.isDownloadedToDevice(): Boolean =
    !localFilePath.isNullOrBlank() || downloadStatus == DownloadStatus.DOWNLOADED

fun LibraryItemEntity.libraryActionLabel(): String =
    if (isSavedInLibrary()) "In Library" else "Add & Download"

fun LibraryItemEntity.downloadStateLabel(progress: Float? = null): String =
    when {
        isDownloadedToDevice() -> "Downloaded"
        downloadStatus == DownloadStatus.DOWNLOADING && progress != null ->
            "Downloading ${progress.formatPercent()}"
        downloadStatus == DownloadStatus.DOWNLOADING -> "Downloading"
        downloadStatus == DownloadStatus.PAUSED && progress != null ->
            "Paused ${progress.formatPercent()}"
        downloadStatus == DownloadStatus.PAUSED -> "Paused"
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
        downloadStatus == DownloadStatus.PAUSED -> "Paused"
        downloadStatus == DownloadStatus.READY -> "Ready"
        downloadStatus == DownloadStatus.WAITING ||
            downloadStatus == DownloadStatus.QUEUED -> "Waiting"
        downloadStatus == DownloadStatus.FAILED -> "Download failed"
        else -> "Not downloaded"
    }

enum class LibrarySeriesDownloadBadgeKind {
    Downloaded,
    Partial,
    Downloading,
    Paused,
    Ready,
    Waiting,
    Failed,
    NotDownloaded,
}

data class LibrarySeriesDownloadBadgeState(
    val kind: LibrarySeriesDownloadBadgeKind,
    val downloadedCount: Int,
    val totalCount: Int,
    val label: String,
)

fun List<LibraryItemEntity>.librarySeriesDownloadBadgeState(): LibrarySeriesDownloadBadgeState {
    val totalCount = size
    val downloadedCount = count { it.isDownloadedToDevice() }

    if (totalCount == 0) {
        return LibrarySeriesDownloadBadgeState(
            kind = LibrarySeriesDownloadBadgeKind.NotDownloaded,
            downloadedCount = 0,
            totalCount = 0,
            label = "Not downloaded",
        )
    }

    if (downloadedCount == totalCount) {
        return LibrarySeriesDownloadBadgeState(
            kind = LibrarySeriesDownloadBadgeKind.Downloaded,
            downloadedCount = downloadedCount,
            totalCount = totalCount,
            label = "All ${totalCount.booksLabel()} downloaded",
        )
    }

    if (downloadedCount > 0) {
        return LibrarySeriesDownloadBadgeState(
            kind = LibrarySeriesDownloadBadgeKind.Partial,
            downloadedCount = downloadedCount,
            totalCount = totalCount,
            label = "$downloadedCount of ${totalCount.booksLabel()} downloaded",
        )
    }

    val highestPriorityItem = firstOrNull { it.downloadStatus == DownloadStatus.DOWNLOADING }
        ?: firstOrNull { it.downloadStatus == DownloadStatus.PAUSED }
        ?: firstOrNull { it.downloadStatus == DownloadStatus.READY }
        ?: firstOrNull { it.downloadStatus == DownloadStatus.WAITING || it.downloadStatus == DownloadStatus.QUEUED }
        ?: firstOrNull { it.downloadStatus == DownloadStatus.FAILED }

    val kind = when (highestPriorityItem?.downloadStatus) {
        DownloadStatus.DOWNLOADING -> LibrarySeriesDownloadBadgeKind.Downloading
        DownloadStatus.PAUSED -> LibrarySeriesDownloadBadgeKind.Paused
        DownloadStatus.READY -> LibrarySeriesDownloadBadgeKind.Ready
        DownloadStatus.WAITING,
        DownloadStatus.QUEUED -> LibrarySeriesDownloadBadgeKind.Waiting
        DownloadStatus.FAILED -> LibrarySeriesDownloadBadgeKind.Failed
        else -> LibrarySeriesDownloadBadgeKind.NotDownloaded
    }

    return LibrarySeriesDownloadBadgeState(
        kind = kind,
        downloadedCount = downloadedCount,
        totalCount = totalCount,
        label = highestPriorityItem?.libraryGridDownloadBadgeLabel() ?: "Not downloaded",
    )
}

private fun Int.booksLabel(): String =
    "$this ${if (this == 1) "book" else "books"}"

private fun Float.formatPercent(): String =
    "${(coerceIn(0f, 1f) * 100).toInt()}%"
