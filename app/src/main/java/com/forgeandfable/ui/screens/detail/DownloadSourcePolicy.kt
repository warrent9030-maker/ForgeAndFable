package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource

object DownloadSourcePolicy {
    const val TORBOX_ONLY_ERROR = "Downloads are only supported through TorBox."

    fun canStartTorBoxDownload(remoteUrl: String?): Boolean = isMagnetUrl(remoteUrl)

    fun canStartTorBoxDownload(item: LibraryItemEntity): Boolean =
        item.torBoxTorrentId != null || canStartTorBoxDownload(item.remoteUrl) || canDirectDownloadTorBoxSource(item)

    fun canDirectDownloadTorBoxSource(item: LibraryItemEntity): Boolean =
        item.source == ContentSource.TORBOX &&
            (
                !item.remoteUrl.isNullOrBlank() ||
                    item.sourceId.startsWith("torbox:usenet:") ||
                    item.sourceId.startsWith("torbox:webdl:")
                ) &&
            !isMagnetUrl(item.remoteUrl)

    fun isMagnetUrl(remoteUrl: String?): Boolean {
        val remote = remoteUrl?.trim().orEmpty()
        return remote.startsWith("magnet:", ignoreCase = true)
    }
}
