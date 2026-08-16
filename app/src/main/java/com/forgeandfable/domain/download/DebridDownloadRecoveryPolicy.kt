package com.forgeandfable.domain.download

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
}
