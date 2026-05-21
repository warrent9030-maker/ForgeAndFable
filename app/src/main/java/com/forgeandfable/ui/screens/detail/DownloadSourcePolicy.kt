package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity

object DownloadSourcePolicy {
    const val TORBOX_ONLY_ERROR = "Downloads are only supported through TorBox."

    fun canStartTorBoxDownload(remoteUrl: String?): Boolean {
        val remote = remoteUrl?.trim().orEmpty()
        return remote.startsWith("magnet:", ignoreCase = true)
    }

    fun canStartTorBoxDownload(item: LibraryItemEntity): Boolean =
        item.torBoxTorrentId != null || canStartTorBoxDownload(item.remoteUrl)
}
