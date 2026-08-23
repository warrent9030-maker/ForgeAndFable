package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus

/**
 * Whether a library row that held a debrid stream preparation should be swept
 * up when that preparation ends without producing anything playable.
 *
 * Stream preparation now writes its row up front, so the multi-minute wait for
 * an uncached torrent survives leaving the screen. The cost of writing early is
 * that abandoning a preparation could leave a torrent-backed row the user never
 * asked to add — which is exactly what the previous "persist only once files are
 * ready" rule existed to avoid.
 *
 * There is no separate "saved to library" flag on an item: the row's existence
 * *is* its library membership. So this cannot infer from the row's contents
 * whether the user put it there. The caller must say whether preparation
 * created the row, and only rows preparation created are ever deleted.
 */
object BookDetailStreamPreparePersistence {
    /**
     * True only for a row this preparation inserted that still holds nothing of
     * the user's: no local file, no transfer in any state, no progress.
     *
     * The content checks are a second line of defence rather than the decision
     * itself — between insert and abandon the user may have started a download
     * on the same row, and that must survive.
     */
    fun shouldDeleteOnAbandon(
        item: LibraryItemEntity,
        insertedByPreparation: Boolean,
    ): Boolean =
        insertedByPreparation &&
            item.localFilePath.isNullOrBlank() &&
            item.localPartPaths.isNullOrBlank() &&
            item.downloadStatus == DownloadStatus.NONE &&
            item.downloadProgress <= 0f
}
