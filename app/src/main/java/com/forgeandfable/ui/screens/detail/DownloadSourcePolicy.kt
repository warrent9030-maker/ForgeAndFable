package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.TorBoxSourceIdentity

object DownloadSourcePolicy {
    const val TORBOX_ONLY_ERROR = "Downloads are only supported through TorBox."

    fun canStartTorBoxDownload(remoteUrl: String?): Boolean = isMagnetUrl(remoteUrl)

    fun canStartTorBoxDownload(item: LibraryItemEntity): Boolean =
        item.torBoxTorrentId != null || canStartTorBoxDownload(item.remoteUrl) || canDirectDownloadTorBoxSource(item)

    fun canDirectDownloadTorBoxSource(item: LibraryItemEntity): Boolean {
        if (isMagnetUrl(item.remoteUrl)) return false

        val hasDirectUrl = !item.remoteUrl.isNullOrBlank()
        val hasTorBoxSourceId = TorBoxSourceIdentity.hasTorBoxSourceId(item.sourceId)
        return when {
            item.source == ContentSource.TORBOX -> hasDirectUrl || hasTorBoxSourceId
            hasTorBoxSourceId -> true
            TorBoxSourceIdentity.isTorBoxDirectUrl(item.remoteUrl) -> true
            else -> false
        }
    }

    fun actionLabel(item: LibraryItemEntity, isAdding: Boolean): String {
        if (isAdding) {
            return when (item.downloadStatus) {
                DownloadStatus.WAITING,
                DownloadStatus.QUEUED -> "Waiting"
                DownloadStatus.DOWNLOADING -> "Downloading"
                else -> "Adding"
            }
        }
        return when {
            item.downloadStatus == DownloadStatus.DOWNLOADED -> "Ready"
            item.downloadStatus == DownloadStatus.FAILED -> "Retry"
            item.downloadStatus == DownloadStatus.WAITING ||
                item.downloadStatus == DownloadStatus.QUEUED -> "Waiting"
            item.downloadStatus == DownloadStatus.DOWNLOADING -> "Resume"
            item.downloadStatus == DownloadStatus.READY -> "Download"
            isMagnetUrl(item.remoteUrl) -> "Add to TorBox"
            item.torBoxTorrentId != null -> "Download"
            canDirectDownloadTorBoxSource(item) -> "Download"
            item.remoteUrl.isNullOrBlank() -> "Unavailable"
            else -> "TorBox only"
        }
    }

    fun isMagnetUrl(remoteUrl: String?): Boolean {
        val remote = remoteUrl?.trim().orEmpty()
        return remote.startsWith("magnet:", ignoreCase = true)
    }
}
