package com.forgeandfable.domain.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.player.DebridCacheProvider
import com.forgeandfable.domain.player.DebridStreamPollResult
import com.forgeandfable.domain.player.DebridStreamPreparePolicy
import com.forgeandfable.domain.player.DebridStreamPreparer
import com.forgeandfable.security.SensitiveDataRedactor
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * Carries the wait for an uncached debrid torrent after the user has left the
 * detail screen.
 *
 * An uncached magnet costs the same provider-side download whether the user
 * meant to stream it or download it, and that can run for many minutes. The
 * download path has always survived that wait through WorkManager; streaming
 * held it in a screen-scoped coroutine, so navigating away discarded the
 * torrent id while the provider carried on caching regardless — and the next
 * Stream tap re-submitted the same magnet and restarted the whole wait.
 *
 * This worker closes that gap. It does no downloading of its own: it polls
 * until the provider resolves the files, writes them to the row, and posts a
 * ready-to-play notification.
 *
 * Not a foreground worker. Nothing is being transferred to the device, so there
 * is no user-visible transfer to justify a foreground service; a plain
 * background worker with retry backoff is the right weight for polling.
 */
@HiltWorker
class DebridStreamPrepareWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val libraryRepository: LibraryRepository,
    private val streamPreparer: DebridStreamPreparer,
    private val notifications: DownloadNotificationManager,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val itemId = inputData.getLong(KEY_ITEM_ID, 0L)
        if (itemId <= 0L) return Result.failure()

        repeat(POLL_ATTEMPTS_PER_RUN) {
            // Re-read every pass: the user may have cancelled the preparation,
            // played the item from elsewhere, or had it resolved by the
            // foreground poll while this worker was between attempts.
            val item = libraryRepository.getById(itemId) ?: return Result.success()
            val torrentId = item.streamPrepareTorrentId
            val provider = item.streamPrepareProvider?.let { name ->
                DebridCacheProvider.entries.firstOrNull { it.name == name }
            }
            if (torrentId.isNullOrBlank() || provider == null) {
                // Cleared by someone else: the preparation is over, either
                // because it succeeded or because the user cancelled it.
                return Result.success()
            }
            if (
                !DebridStreamPreparePolicy.hasLivePreparation(
                    streamPrepareTorrentId = torrentId,
                    streamPrepareStartedAt = item.streamPrepareStartedAt,
                    now = System.currentTimeMillis(),
                )
            ) {
                clearPreparation(itemId, "Preparing this stream took too long and was stopped.")
                return Result.success()
            }

            when (val result = streamPreparer.pollOnce(item, provider, torrentId)) {
                is DebridStreamPollResult.Ready -> {
                    notifications.notifyStreamReady(result.item)
                    return Result.success()
                }
                is DebridStreamPollResult.Failed -> {
                    clearPreparation(
                        itemId,
                        SensitiveDataRedactor.redactMessage(result.reason)
                            ?.takeIf { it.isNotBlank() }
                            ?.let { "This torrent failed on the provider: $it" }
                            ?: "This torrent failed on the provider and cannot be played.",
                    )
                    return Result.success()
                }
                is DebridStreamPollResult.NoPlayableFiles -> {
                    clearPreparation(itemId, result.detail ?: "No playable audio was found in this release.")
                    return Result.success()
                }
                is DebridStreamPollResult.NeedsFileChoice -> {
                    // Picking a file needs the user. Stop polling and leave the
                    // preparation on the row so the detail screen offers the
                    // choice next time it is opened.
                    return Result.success()
                }
                is DebridStreamPollResult.Waiting,
                DebridStreamPollResult.NotVisibleYet,
                -> delay(POLL_DELAY_MS)
            }
        }

        // Still caching. Hand back to WorkManager rather than looping forever in
        // one run, so the wait survives process death and respects backoff.
        return Result.retry()
    }

    /**
     * Ends the preparation and records why on the row, so the detail screen can
     * explain what happened instead of silently showing no stream.
     */
    private suspend fun clearPreparation(itemId: Long, error: String) {
        val item = libraryRepository.getById(itemId) ?: return
        libraryRepository.update(
            item.copy(
                streamPrepareTorrentId = null,
                streamPrepareProvider = null,
                streamPrepareStartedAt = null,
                downloadError = error,
            ),
        )
    }

    companion object {
        private const val KEY_ITEM_ID = "item_id"
        private const val WORK_NAME = "debrid_stream_prepare"

        /**
         * Attempts inside a single run, before handing back to WorkManager. Kept
         * short so a run does not hold a wakelock for minutes; backoff carries
         * the rest of the wait.
         */
        private const val POLL_ATTEMPTS_PER_RUN = 20
        private const val POLL_DELAY_MS = 15_000L

        fun workName(itemId: Long): String = "$WORK_NAME:$itemId"

        fun enqueue(context: Context, itemId: Long) {
            require(itemId > 0L)
            val request = OneTimeWorkRequestBuilder<DebridStreamPrepareWorker>()
                .setInputData(workDataOf(KEY_ITEM_ID to itemId))
                .setConstraints(
                    // Polling a provider API is cheap, so unlike a transfer this
                    // does not need to wait for unmetered network.
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                workName(itemId),
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun cancel(context: Context, itemId: Long) {
            WorkManager.getInstance(context).cancelUniqueWork(workName(itemId))
        }
    }
}
