package com.forgeandfable.domain.download

import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus

/** Called under the item's download lock by both individual and batch workers. */
internal object DownloadAttemptRunner {
    suspend fun run(
        itemId: Long,
        read: suspend (Long) -> LibraryItemEntity?,
        persist: suspend (LibraryItemEntity) -> Boolean,
        process: suspend (LibraryItemEntity) -> Boolean,
    ): Boolean {
        var item = read(itemId) ?: return false
        if (item.isHaltedOrComplete()) return false
        if (item.downloadStatus == DownloadStatus.FAILED) {
            if (!DownloadAttemptPolicy.isRetryEligible(item)) return false
            item = item.copy(
                downloadStatus = DownloadStatus.WAITING,
                retryCount = item.retryCount + 1,
                downloadError = "Retrying download",
            )
            if (!persist(item)) return false
        }
        val waiting = process(item)
        val after = read(itemId) ?: return false
        if (after.isHaltedOrComplete()) return false
        return if (after.downloadStatus == DownloadStatus.FAILED) DownloadAttemptPolicy.isRetryEligible(after) else waiting
    }

    private fun LibraryItemEntity.isHaltedOrComplete(): Boolean =
        downloadCancellationRequested || !localFilePath.isNullOrBlank() ||
            downloadStatus in setOf(DownloadStatus.PAUSED, DownloadStatus.DOWNLOADED, DownloadStatus.NONE)
}
