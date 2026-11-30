package com.forgeandfable.domain.download

import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType

enum class DownloadTransferHalt {
    NONE,
    PAUSE,
    CANCEL,
}

enum class DownloadQueueLevelAction {
    PAUSE_ALL,
    RESUME_ALL,
}

enum class DownloadNotificationAction {
    PAUSE,
    RESUME,
    CANCEL,
    PAUSE_ALL,
}

data class DownloadQueueItem(
    val mediaType: MediaType,
    val status: DownloadStatus,
    val cancellationRequested: Boolean,
)

/**
 * Pause vs cancel vs cold-start recovery for the download queue.
 *
 * Pause is a durable hold: it must never set [LibraryItemEntity.downloadCancellationRequested],
 * must keep completed multipart parts, and must not be picked up by the batch worker.
 * Cancel still wins if both markers are present.
 */
object DownloadQueueControlPolicy {
    fun canPause(
        mediaType: MediaType,
        status: DownloadStatus,
        cancellationRequested: Boolean,
    ): Boolean {
        if (cancellationRequested) return false
        return when (status) {
            DownloadStatus.QUEUED,
            DownloadStatus.WAITING,
            DownloadStatus.DOWNLOADING,
            -> true
            DownloadStatus.READY -> mediaType != MediaType.AUDIOBOOK
            DownloadStatus.PAUSED,
            DownloadStatus.DOWNLOADED,
            DownloadStatus.FAILED,
            DownloadStatus.NONE,
            -> false
        }
    }

    fun canResume(
        status: DownloadStatus,
        cancellationRequested: Boolean,
    ): Boolean = status == DownloadStatus.PAUSED && !cancellationRequested

    fun canCancel(status: DownloadStatus): Boolean =
        status in setOf(
            DownloadStatus.QUEUED,
            DownloadStatus.WAITING,
            DownloadStatus.READY,
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED,
            DownloadStatus.FAILED,
        )

    fun transferHalt(
        cancellationRequested: Boolean,
        status: DownloadStatus,
        workerStopped: Boolean,
    ): DownloadTransferHalt {
        if (cancellationRequested) return DownloadTransferHalt.CANCEL
        if (status == DownloadStatus.PAUSED) return DownloadTransferHalt.PAUSE
        if (workerStopped) return DownloadTransferHalt.CANCEL
        return DownloadTransferHalt.NONE
    }

    fun shouldRollBackCompletedParts(halt: DownloadTransferHalt): Boolean =
        halt == DownloadTransferHalt.CANCEL

    fun shouldResetProgress(halt: DownloadTransferHalt): Boolean =
        halt == DownloadTransferHalt.CANCEL

    fun isVisibleInQueue(status: DownloadStatus): Boolean =
        status in setOf(
            DownloadStatus.FAILED,
            DownloadStatus.QUEUED,
            DownloadStatus.WAITING,
            DownloadStatus.READY,
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED,
        )

    fun includeInBatchRecovery(
        mediaType: MediaType,
        downloadStatus: DownloadStatus,
    ): Boolean {
        if (downloadStatus == DownloadStatus.PAUSED) return false
        return DebridDownloadRecoveryPolicy.includeInBatchRecovery(mediaType, downloadStatus)
    }

    fun queueLevelAction(items: List<DownloadQueueItem>): DownloadQueueLevelAction? {
        if (items.any { canPause(it.mediaType, it.status, it.cancellationRequested) }) {
            return DownloadQueueLevelAction.PAUSE_ALL
        }
        if (items.any { canResume(it.status, it.cancellationRequested) }) {
            return DownloadQueueLevelAction.RESUME_ALL
        }
        return null
    }

    fun itemNotificationActions(
        isPaused: Boolean,
        isCancelled: Boolean,
    ): List<DownloadNotificationAction> {
        if (isCancelled) return emptyList()
        return if (isPaused) {
            listOf(DownloadNotificationAction.RESUME, DownloadNotificationAction.CANCEL)
        } else {
            listOf(DownloadNotificationAction.PAUSE, DownloadNotificationAction.CANCEL)
        }
    }

    fun summaryNotificationActions(hasPausableItems: Boolean): List<DownloadNotificationAction> =
        if (hasPausableItems) listOf(DownloadNotificationAction.PAUSE_ALL) else emptyList()
}
