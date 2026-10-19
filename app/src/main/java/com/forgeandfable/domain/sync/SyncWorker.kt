package com.forgeandfable.domain.sync

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.forgeandfable.data.local.dao.ScraperConfigDao
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.security.SensitiveDataRedactor
import com.forgeandfable.domain.scraper.ScraperEngine
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager worker that runs all active scraper configs
 * to pull fresh metadata and populate the local library.
 *
 * Schedule once at app startup:
 * ```kotlin
 * SyncWorker.schedule(context)
 * ```
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val scraperConfigDao: ScraperConfigDao,
    private val scraperEngine: ScraperEngine,
    private val libraryRepository: LibraryRepository,
    private val scraperConfigRepository: ScraperConfigRepository,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val mode = inputData.getString(KEY_SYNC_MODE) ?: SYNC_MODE_SCHEDULED
        Log.d(TAG, "SyncWorker started ($mode)")

        return try {
            val activeConfigs = scraperConfigDao.observeActive()
            var successCount = 0
            var failCount = 0
            var skippedCount = 0

            activeConfigs.first().forEach { config ->
                try {
                    val items = scraperEngine.sync(config)
                    items.fold(
                        onSuccess = { syncBatch ->
                            if (!syncBatch.attempted) {
                                skippedCount++
                                return@fold
                            }
                            val libraryItems = syncBatch.items
                            // Insert each item (skip duplicates by source + sourceId)
                            libraryItems.forEach { item ->
                                val existing = libraryRepository.findBySource(
                                    item.source.name,
                                    item.sourceId,
                                )
                                if (existing == null) {
                                    libraryRepository.insert(item)
                                }
                            }
                            scraperConfigRepository.setStatus(config.id, ScraperStatus.ACTIVE)
                            successCount++
                            Log.d(TAG, "Synced ${config.name}: ${libraryItems.size} items")
                        },
                        onFailure = { error ->
                            if (error is CancellationException) throw error
                            val safeMessage = SensitiveDataRedactor.redactMessage(error.message)
                            scraperConfigRepository.setStatus(
                                config.id,
                                ScraperStatus.ERROR,
                                safeMessage,
                            )
                            failCount++
                            Log.e(TAG, "Failed ${config.name}: ${safeMessage ?: "request failed"}")
                        },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val safeMessage = SensitiveDataRedactor.redactMessage(e.message)
                    scraperConfigRepository.setStatus(
                        config.id,
                        ScraperStatus.ERROR,
                        safeMessage,
                    )
                    failCount++
                    // Audit fix B14: previous code swallowed exceptions
                    // and returned Result.success() at the end. Now we
                    // surface a partial failure by returning retry() when
                    // every sync failed and at least one errored.
                    Log.e(TAG, "Exception syncing ${config.name}: ${safeMessage ?: "request failed"}")
                }
            }

            Log.d(TAG, "SyncWorker done ($mode): $successCount ok, $failCount failed, $skippedCount skipped")
            // Audit fix B14: surface partial / total failure to WorkManager
            // so the next scheduler tick can decide to retry. Previously
            // every result was Result.success() regardless of failCount.
            when {
                failCount == 0 -> Result.success()
                successCount == 0 -> Result.retry()
                else -> Result.success() // partial — some good, some bad
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val safeMessage = SensitiveDataRedactor.redactMessage(e.message) ?: "request failed"
            Log.e(TAG, "SyncWorker failed ($mode): $safeMessage")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "ForgeSyncWorker"
        private const val WORK_NAME = "forge_scraper_sync"
        private const val KEY_SYNC_MODE = "sync_mode"
        private const val SYNC_MODE_SCHEDULED = "scheduled"
        private const val SYNC_MODE_MANUAL = "manual"

        /**
         * Every sync is a network request. Run offline, each source fails and is
         * marked as errored for a reason that has nothing to do with the source.
         */
        private val requiresNetwork = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /**
         * Schedule recurring sync every 6 hours with a 15-minute initial delay.
         * Call this once — it enqueues a unique periodic work.
         */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(
                repeatInterval = 6, TimeUnit.HOURS,
                flexTimeInterval = 30, TimeUnit.MINUTES,
            )
                .addTag(TAG)
                .setConstraints(requiresNetwork)
                .setInitialDelay(15, TimeUnit.MINUTES)
                .build()

            // UPDATE rather than KEEP so installs that already have the work
            // scheduled pick up the network constraint; it keeps their schedule.
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        /** One-shot manual sync — triggerable from the UI. */
        fun enqueueOneShot(context: Context) {
            val request = androidx.work.OneTimeWorkRequestBuilder<SyncWorker>()
                .addTag(TAG)
                .setConstraints(requiresNetwork)
                .setInputData(workDataOf(KEY_SYNC_MODE to SYNC_MODE_MANUAL))
                .build()

            WorkManager.getInstance(context).enqueue(request)
        }

        /** Cancel all scheduled syncs. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        }
    }
}
