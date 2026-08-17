package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.TorBoxSourceIdentity

object DownloadSourcePolicy {
    const val TORBOX_ONLY_ERROR = "Downloads are only supported through TorBox or Real-Debrid."

    fun canStartTorBoxDownload(remoteUrl: String?): Boolean = isMagnetUrl(remoteUrl)

    fun canStartTorBoxDownload(item: LibraryItemEntity): Boolean =
        item.torBoxTorrentId != null ||
            canStartTorBoxDownload(item.remoteUrl) ||
            canDirectDownloadTorBoxSource(item) ||
            torBoxAddSourceType(item) != null

    fun canStartRealDebridDownload(remoteUrl: String?): Boolean =
        isMagnetUrl(remoteUrl) || !remoteUrl.isNullOrBlank()

    fun canStartRealDebridDownload(item: LibraryItemEntity): Boolean =
        item.realDebridTorrentId != null ||
            item.source == ContentSource.REAL_DEBRID ||
            (torBoxAddSourceType(item) != TorBoxSourceType.USENET && canStartRealDebridDownload(item.remoteUrl))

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

    fun torBoxAddSourceType(item: LibraryItemEntity): TorBoxSourceType? {
        val remote = item.remoteUrl?.trim().orEmpty()
        if (remote.isBlank()) return null
        if (isMagnetUrl(remote)) return TorBoxSourceType.TORRENT
        if (isTorBoxUsenetSource(item)) return TorBoxSourceType.USENET
        return if (isHttpUrl(remote) && !TorBoxSourceIdentity.isTorBoxDirectUrl(remote)) {
            TorBoxSourceType.WEBDL
        } else {
            null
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
            item.downloadStatus == DownloadStatus.PAUSED -> "Resume"
            item.downloadStatus == DownloadStatus.WAITING ||
                item.downloadStatus == DownloadStatus.QUEUED -> "Waiting"
            item.downloadStatus == DownloadStatus.DOWNLOADING -> "Resume"
            item.downloadStatus == DownloadStatus.READY -> "Download"
            item.realDebridTorrentId != null || item.source == ContentSource.REAL_DEBRID -> "Download"
            isMagnetUrl(item.remoteUrl) && (torBoxEnabled || realDebridEnabled) -> "Add & Download"
            item.torBoxTorrentId != null -> "Download"
            canDirectDownloadTorBoxSource(item) -> "Download"
            canStartDownload(item, torBoxEnabled, realDebridEnabled) -> "Add & Download"
            !item.remoteUrl.isNullOrBlank() && torBoxEnabled && !realDebridEnabled -> "Needs Real-Debrid"
            !item.remoteUrl.isNullOrBlank() -> "Unavailable"
            item.remoteUrl.isNullOrBlank() -> "Unavailable"
            else -> if (realDebridEnabled) "TorBox/Real-Debrid required" else "TorBox only"
        }
    }

    fun isMagnetUrl(remoteUrl: String?): Boolean {
        val remote = remoteUrl?.trim().orEmpty()
        return remote.startsWith("magnet:", ignoreCase = true)
    }

    private fun isClearlyTorBoxRoutable(item: LibraryItemEntity): Boolean =
        item.source == ContentSource.TORBOX ||
            TorBoxSourceIdentity.hasTorBoxSourceId(item.sourceId) ||
            TorBoxSourceIdentity.isTorBoxDirectUrl(item.remoteUrl) ||
            sourceText(item).contains("torbox")

    private fun isTorBoxUsenetSource(item: LibraryItemEntity): Boolean {
        val text = sourceText(item)
        return isClearlyTorBoxRoutable(item) &&
            (
                text.contains("usenet") ||
                    text.contains("nzb") ||
                    text.contains("binsearch")
                )
    }

    private fun sourceText(item: LibraryItemEntity): String =
        listOf(
            item.source.name,
            item.sourceId,
            item.description,
            item.title,
            item.remoteUrl.orEmpty(),
        ).joinToString(" ").lowercase()

    private fun isHttpUrl(remoteUrl: String): Boolean =
        remoteUrl.startsWith("http://", ignoreCase = true) ||
            remoteUrl.startsWith("https://", ignoreCase = true)
}
