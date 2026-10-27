package com.forgeandfable.domain.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType

/**
 * Rules for which library rows the batch download worker may pick up on cold start.
 */
object DebridDownloadRecoveryPolicy {
    /**
     * READY audiobooks are streamable via debrid and must not be treated as
     * "resume local download" by the batch worker. Explicit [DebridDownloadRetryWorker.enqueueItem]
     * still processes a specific READY item when the user chose Add & Download.
     */
    fun includeInBatchRecovery(
        mediaType: MediaType,
        downloadStatus: DownloadStatus,
    ): Boolean {
        if (downloadStatus == DownloadStatus.PAUSED) return false
        return !(mediaType == MediaType.AUDIOBOOK && downloadStatus == DownloadStatus.READY)
    }

    /**
     * Whether a cold start has anything for the batch worker to pick up. The
     * worker filters further; this only spares an empty run, which still
     * promoted itself to a foreground service.
     */
    fun hasBatchWork(
        pending: List<LibraryItemEntity>,
        retryable: List<LibraryItemEntity>,
    ): Boolean = retryable.isNotEmpty() || pending.any { item ->
        item.localFilePath.isNullOrBlank() &&
            includeInBatchRecovery(mediaType = item.mediaType, downloadStatus = item.downloadStatus)
    }
}
