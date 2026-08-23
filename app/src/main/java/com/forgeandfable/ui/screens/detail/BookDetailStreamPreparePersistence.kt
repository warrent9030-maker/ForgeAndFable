package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus

/**
 * Whether a library row that held a debrid stream preparation is worth keeping
 * once that preparation ends.
 *
 * Stream preparation now writes its row up front, so the multi-minute wait for
 * an uncached torrent survives leaving the screen. The cost of writing early is
 * that abandoning a preparation could leave a torrent-backed row the user never
 * asked to add — which is exactly what the previous "persist only when ready"
 * rule existed to avoid. This decides which of those rows to sweep up.
 */
object BookDetailStreamPreparePersistence {
    /**
     * True when the row holds nothing but the abandoned preparation: no local
     * file, no transfer in any state, no reading position, and not in any
     * collection the user built.
     *
     * Anything else — a downloaded copy, a paused transfer, a book the user
     * saved deliberately — is kept, because deleting it would destroy something
     * the preparation did not create.
     */
    fun isBareStreamPrepareRow(item: LibraryItemEntity): Boolean =
        item.localFilePath.isNullOrBlank() &&
            item.localPartPaths.isNullOrBlank() &&
            item.downloadStatus == DownloadStatus.NONE &&
            item.downloadProgress <= 0f &&
            !item.isInLibrary
}
