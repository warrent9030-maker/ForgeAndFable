package com.forgeandfable.domain.download

import android.content.Context
import androidx.work.WorkManager
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.download.TransferIdentityPolicy
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared pause / resume / cancel entry point for Home, book detail, and
 * notification actions. Room is always updated before WorkManager is asked to
 * stop, matching the existing cancel-first persistence rule.
 */
@Singleton
class DownloadQueueController @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val libraryRepository: LibraryRepository,
    private val userSettingsDao: UserSettingsDao,
    private val notifications: DownloadNotificationManager,
    private val appStorageDownloader: AppStorageDownloader,
) {
    suspend fun pauseItem(itemId: Long): Boolean {
        if (itemId <= 0L) return false
        val item = libraryRepository.getById(itemId) ?: return false
        if (
            !DownloadQueueControlPolicy.canPause(
                mediaType = item.mediaType,
                status = item.downloadStatus,
                cancellationRequested = item.downloadCancellationRequested,
            )
        ) {
            return false
        }
        if (!libraryRepository.requestDownloadPause(itemId)) return false
        WorkManager.getInstance(appContext)
            .cancelUniqueWork(DebridDownloadRetryWorker.workName(itemId))
        libraryRepository.getById(itemId)?.let(notifications::notifyPaused)
        return true
    }

    suspend fun resumeItem(itemId: Long): Boolean {
        if (itemId <= 0L) return false
        if (!libraryRepository.requestDownloadResume(itemId)) return false
        val allowMobileData = userSettingsDao.get()?.allowMobileDataDownloads == true
        DebridDownloadRetryWorker.enqueueItem(appContext, itemId, allowMobileData)
        return true
    }

    suspend fun cancelItem(itemId: Long): Boolean {
        if (itemId <= 0L) return false
        libraryRepository.requestDownloadCancellation(itemId)
        WorkManager.getInstance(appContext)
            .cancelUniqueWork(DebridDownloadRetryWorker.workName(itemId))
        if (DebridDownloadLocks.tryAcquire(itemId)) {
            try { libraryRepository.getById(itemId)?.let { TransferIdentityPolicy.forItem(it).forEach(appStorageDownloader::discardPartialForIdentity) } }
            finally { DebridDownloadLocks.release(itemId) }
        }
        notifications.cancelItem(itemId)
        return true
    }

    suspend fun pauseAll(): Int {
        val pending = libraryRepository.getPendingDebridDownloads()
        return pending.count { pauseItem(it.id) }
    }

    suspend fun resumeAll(): Int {
        val paused = libraryRepository.getPausedDownloads()
        return paused.count { resumeItem(it.id) }
    }

    fun queueItems(items: List<LibraryItemEntity>): List<DownloadQueueItem> =
        items
            .filter { DownloadQueueControlPolicy.isVisibleInQueue(it.downloadStatus) }
            .map {
                DownloadQueueItem(
                    mediaType = it.mediaType,
                    status = it.downloadStatus,
                    cancellationRequested = it.downloadCancellationRequested,
                )
            }
}
