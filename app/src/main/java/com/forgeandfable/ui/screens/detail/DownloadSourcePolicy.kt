package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.TorBoxSourceIdentity

object DownloadSourcePolicy {
    const val TORBOX_ONLY_ERROR = "Downloads are only supported through TorBox or Real-Debrid."

    fun canStartTorBoxDownload(remoteUrl: String?): Boolean = isMagnetUrl(remoteUrl)

    fun canStartTorBoxDownload(item: LibraryItemEntity): Boolean =
        item.torBoxTorrentId != null || canStartTorBoxDownload(item.remoteUrl) || canDirectDownloadTorBoxSource(item)

    fun canStartRealDebridDownload(remoteUrl: String?): Boolean =
        isMagnetUrl(remoteUrl) || !remoteUrl.isNullOrBlank()

    fun canStartRealDebridDownload(item: LibraryItemEntity): Boolean =
        item.realDebridTorrentId != null || item.source == ContentSource.REAL_DEBRID || canStartRealDebridDownload(item.remoteUrl)

    fun canStartDownload(
        item: LibraryItemEntity,
        torBoxEnabled: Boolean = true,
        realDebridEnabled: Boolean = false,
    ): Boolean =
        (torBoxEnabled && canStartTorBoxDownload(item)) ||
            (realDebridEnabled && canStartRealDebridDownload(item))

    fun canStartDownload(item: LibraryItemEntity): Boolean =
        canStartTorBoxDownload(item) || canStartRealDebridDownload(item)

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

    fun actionLabel(
        item: LibraryItemEntity,
        isAdding: Boolean,
        torBoxEnabled: Boolean = true,
        realDebridEnabled: Boolean = false,
    ): String {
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
            item.realDebridTorrentId != null || item.source == ContentSource.REAL_DEBRID -> "Download"
            isMagnetUrl(item.remoteUrl) && torBoxEnabled -> "Add to TorBox"
            isMagnetUrl(item.remoteUrl) && realDebridEnabled -> "Add to Real-Debrid"
            item.torBoxTorrentId != null -> "Download"
            canDirectDownloadTorBoxSource(item) -> "Download"
            !item.remoteUrl.isNullOrBlank() && !canStartTorBoxDownload(item) -> "Add to Real-Debrid"
            !item.remoteUrl.isNullOrBlank() && realDebridEnabled -> "Add to Real-Debrid"
            item.remoteUrl.isNullOrBlank() -> "Unavailable"
            else -> if (realDebridEnabled) "TorBox/Real-Debrid required" else "TorBox only"
        }
    }

    fun isMagnetUrl(remoteUrl: String?): Boolean {
        val remote = remoteUrl?.trim().orEmpty()
        return remote.startsWith("magnet:", ignoreCase = true)
    }
}
