package com.forgeandfable.domain.download

import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueControlPolicyTest {
    @Test
    fun pauseIsAllowedWhileATransferIsQueuedWaitingOrDownloading() {
        listOf(DownloadStatus.QUEUED, DownloadStatus.WAITING, DownloadStatus.DOWNLOADING).forEach { status ->
            assertTrue(
                "expected pause for $status",
                DownloadQueueControlPolicy.canPause(
                    mediaType = MediaType.AUDIOBOOK,
                    status = status,
                    cancellationRequested = false,
                ),
            )
        }
    }

    @Test
    fun pauseIsAllowedForReadyEbooksThatBatchRecoveryWouldStart() {
        assertTrue(
            DownloadQueueControlPolicy.canPause(
                mediaType = MediaType.EBOOK,
                status = DownloadStatus.READY,
                cancellationRequested = false,
            ),
        )
    }

    @Test
    fun pauseDoesNotApplyToReadyAudiobooksLeftAfterStreaming() {
        assertFalse(
            DownloadQueueControlPolicy.canPause(
                mediaType = MediaType.AUDIOBOOK,
                status = DownloadStatus.READY,
                cancellationRequested = false,
            ),
        )
    }

    @Test
    fun pauseIsRefusedOnceCancellationIsPersisted() {
        assertFalse(
            DownloadQueueControlPolicy.canPause(
                mediaType = MediaType.EBOOK,
                status = DownloadStatus.DOWNLOADING,
                cancellationRequested = true,
            ),
        )
    }

    @Test
    fun pauseIsRefusedForTerminalOrIdleStatuses() {
        listOf(
            DownloadStatus.PAUSED,
            DownloadStatus.DOWNLOADED,
            DownloadStatus.FAILED,
            DownloadStatus.NONE,
        ).forEach { status ->
            assertFalse(
                "did not expect pause for $status",
                DownloadQueueControlPolicy.canPause(
                    mediaType = MediaType.EBOOK,
                    status = status,
                    cancellationRequested = false,
                ),
            )
        }
    }

    @Test
    fun resumeIsOnlyForPausedRowsThatWereNotCancelled() {
        assertTrue(
            DownloadQueueControlPolicy.canResume(
                status = DownloadStatus.PAUSED,
                cancellationRequested = false,
            ),
        )
        assertFalse(
            DownloadQueueControlPolicy.canResume(
                status = DownloadStatus.PAUSED,
                cancellationRequested = true,
            ),
        )
        assertFalse(
            DownloadQueueControlPolicy.canResume(
                status = DownloadStatus.DOWNLOADING,
                cancellationRequested = false,
            ),
        )
    }

    @Test
    fun cancelStillAppliesToPausedRows() {
        assertTrue(DownloadQueueControlPolicy.canCancel(DownloadStatus.PAUSED))
        assertTrue(DownloadQueueControlPolicy.canCancel(DownloadStatus.DOWNLOADING))
        assertTrue(DownloadQueueControlPolicy.canCancel(DownloadStatus.FAILED))
        assertFalse(DownloadQueueControlPolicy.canCancel(DownloadStatus.DOWNLOADED))
        assertFalse(DownloadQueueControlPolicy.canCancel(DownloadStatus.NONE))
    }

    @Test
    fun persistedCancelWinsOverPauseWhenTheWorkerStops() {
        assertEquals(
            DownloadTransferHalt.CANCEL,
            DownloadQueueControlPolicy.transferHalt(
                cancellationRequested = true,
                status = DownloadStatus.PAUSED,
                workerStopped = true,
            ),
        )
    }

    @Test
    fun persistedPauseIsNotTreatedAsCancelWhenWorkIsStopped() {
        assertEquals(
            DownloadTransferHalt.PAUSE,
            DownloadQueueControlPolicy.transferHalt(
                cancellationRequested = false,
                status = DownloadStatus.PAUSED,
                workerStopped = true,
            ),
        )
    }

    @Test
    fun workerStopWithoutPauseOrCancelKeepsExistingCancelSemantics() {
        assertEquals(
            DownloadTransferHalt.CANCEL,
            DownloadQueueControlPolicy.transferHalt(
                cancellationRequested = false,
                status = DownloadStatus.DOWNLOADING,
                workerStopped = true,
            ),
        )
    }

    @Test
    fun aRunningTransferWithoutMarkersIsNotHalted() {
        assertEquals(
            DownloadTransferHalt.NONE,
            DownloadQueueControlPolicy.transferHalt(
                cancellationRequested = false,
                status = DownloadStatus.DOWNLOADING,
                workerStopped = false,
            ),
        )
    }

    @Test
    fun cancelRollsBackCompletedPartsAndPauseDoesNot() {
        assertTrue(DownloadQueueControlPolicy.shouldRollBackCompletedParts(DownloadTransferHalt.CANCEL))
        assertFalse(DownloadQueueControlPolicy.shouldRollBackCompletedParts(DownloadTransferHalt.PAUSE))
        assertFalse(DownloadQueueControlPolicy.shouldRollBackCompletedParts(DownloadTransferHalt.NONE))
    }

    @Test
    fun pauseKeepsStoredProgressWhileCancelResetsIt() {
        assertFalse(DownloadQueueControlPolicy.shouldResetProgress(DownloadTransferHalt.PAUSE))
        assertTrue(DownloadQueueControlPolicy.shouldResetProgress(DownloadTransferHalt.CANCEL))
    }

    @Test
    fun failedRowsStayVisible() {
        assertTrue(DownloadQueueControlPolicy.isVisibleInQueue(DownloadStatus.FAILED))
    }

    @Test
    fun pausedRowsAreVisibleInTheQueueButSkippedByBatchRecovery() {
        assertTrue(DownloadQueueControlPolicy.isVisibleInQueue(DownloadStatus.PAUSED))
        assertTrue(DownloadQueueControlPolicy.isVisibleInQueue(DownloadStatus.DOWNLOADING))
        assertFalse(DownloadQueueControlPolicy.isVisibleInQueue(DownloadStatus.DOWNLOADED))
        assertFalse(
            DownloadQueueControlPolicy.includeInBatchRecovery(
                mediaType = MediaType.EBOOK,
                downloadStatus = DownloadStatus.PAUSED,
            ),
        )
        assertFalse(
            DownloadQueueControlPolicy.includeInBatchRecovery(
                mediaType = MediaType.AUDIOBOOK,
                downloadStatus = DownloadStatus.READY,
            ),
        )
        assertTrue(
            DownloadQueueControlPolicy.includeInBatchRecovery(
                mediaType = MediaType.AUDIOBOOK,
                downloadStatus = DownloadStatus.DOWNLOADING,
            ),
        )
    }

    @Test
    fun queueHeaderPrefersPauseAllWhileAnythingIsStillRunning() {
        assertEquals(
            DownloadQueueLevelAction.PAUSE_ALL,
            DownloadQueueControlPolicy.queueLevelAction(
                listOf(
                    QueueItem(MediaType.EBOOK, DownloadStatus.DOWNLOADING, cancellationRequested = false),
                    QueueItem(MediaType.EBOOK, DownloadStatus.PAUSED, cancellationRequested = false),
                ),
            ),
        )
    }

    @Test
    fun queueHeaderIsResumeAllWhenEveryVisibleItemIsPaused() {
        assertEquals(
            DownloadQueueLevelAction.RESUME_ALL,
            DownloadQueueControlPolicy.queueLevelAction(
                listOf(
                    QueueItem(MediaType.EBOOK, DownloadStatus.PAUSED, cancellationRequested = false),
                    QueueItem(MediaType.AUDIOBOOK, DownloadStatus.PAUSED, cancellationRequested = false),
                ),
            ),
        )
    }

    @Test
    fun queueHeaderIsHiddenWhenNothingCanBePausedOrResumed() {
        assertNull(
            DownloadQueueControlPolicy.queueLevelAction(
                listOf(QueueItem(MediaType.AUDIOBOOK, DownloadStatus.READY, cancellationRequested = false)),
            ),
        )
    }

    @Test
    fun itemNotificationsKeepCancelAndSwapPauseForResume() {
        assertEquals(
            listOf(DownloadNotificationAction.PAUSE, DownloadNotificationAction.CANCEL),
            DownloadQueueControlPolicy.itemNotificationActions(isPaused = false, isCancelled = false),
        )
        assertEquals(
            listOf(DownloadNotificationAction.RESUME, DownloadNotificationAction.CANCEL),
            DownloadQueueControlPolicy.itemNotificationActions(isPaused = true, isCancelled = false),
        )
        assertEquals(
            emptyList<DownloadNotificationAction>(),
            DownloadQueueControlPolicy.itemNotificationActions(isPaused = false, isCancelled = true),
        )
    }

    @Test
    fun summaryNotificationOffersPauseAllOnlyWhileTransfersAreActive() {
        assertEquals(
            listOf(DownloadNotificationAction.PAUSE_ALL),
            DownloadQueueControlPolicy.summaryNotificationActions(hasPausableItems = true),
        )
        assertEquals(
            emptyList<DownloadNotificationAction>(),
            DownloadQueueControlPolicy.summaryNotificationActions(hasPausableItems = false),
        )
    }

    private fun QueueItem(
        mediaType: MediaType,
        status: DownloadStatus,
        cancellationRequested: Boolean,
    ) = DownloadQueueItem(
        mediaType = mediaType,
        status = status,
        cancellationRequested = cancellationRequested,
    )
}
