package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.ui.model.isSavedInLibrary

/** Why the detail screen already knows which source this book plays from. */
enum class SettledSourceReason {
    /** The file (or every audio part) is on this device. */
    LOCAL_COPY,

    /** A debrid transfer or stream handle is already attached to the row. */
    CHOSEN_STREAM,
}

/**
 * Decides whether opening the detail screen needs a scraper search at all.
 *
 * Searching every configured provider costs seconds and network on a screen the
 * user usually opens to press play. Once a source has been settled — the book is
 * downloaded, or streaming was already started from a source they picked — the
 * search only re-offers a choice that has been made, so it is skipped until the
 * user explicitly asks for other sources.
 */
object SettledSourcePolicy {

    fun isSettled(item: LibraryItemEntity?): Boolean = reason(item) != null

    fun reason(item: LibraryItemEntity?): SettledSourceReason? {
        if (item == null || !item.isSavedInLibrary()) return null
        if (hasLocalCopy(item)) return SettledSourceReason.LOCAL_COPY
        // A failed transfer is exactly when the user needs the other sources back.
        if (item.downloadStatus == DownloadStatus.FAILED) return null
        if (hasChosenStreamSource(item)) return SettledSourceReason.CHOSEN_STREAM
        return null
    }

    private fun hasLocalCopy(item: LibraryItemEntity): Boolean =
        !item.localFilePath.isNullOrBlank() ||
            DebridAudioParts.decodeLocalPaths(item.localPartPaths).isNotEmpty() ||
            item.downloadStatus == DownloadStatus.DOWNLOADED

    /**
     * Debrid ids only reach the row once a transfer or stream was prepared for
     * this book, so their presence is the durable record of the user's pick. A
     * plain remote URL is not, since a saved search result can carry one without
     * ever having been played — that needs a play to have happened.
     */
    private fun hasChosenStreamSource(item: LibraryItemEntity): Boolean = when {
        item.torBoxTorrentId != null -> true
        !item.realDebridTorrentId.isNullOrBlank() -> true
        item.source == ContentSource.TORBOX || item.source == ContentSource.REAL_DEBRID -> false
        else -> item.lastOpenedAt != null && !item.remoteUrl.isNullOrBlank()
    }
}
