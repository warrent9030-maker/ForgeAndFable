package com.forgeandfable.data.backup

import android.content.Context
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.model.DownloadStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Queues provider-backed books for re-download after a restore.
 *
 * Restored rows land as [DownloadStatus.NONE], which the retry worker ignores,
 * so without this pass a restored audiobook from TorBox or Real-Debrid sits in
 * the library with nothing to play and no explanation. Local-only imports are
 * never queued: their files were never in the backup, and the user has to point
 * the app at them again.
 */
@Singleton
class RestoredDownloadQueue @Inject constructor(
    @ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val userSettingsDao: UserSettingsDao,
) {
    suspend fun enqueue(summary: BackupImportSummary) {
        if (summary.redownloadableItemIds.isEmpty()) return
        val allowMobileData = userSettingsDao.get()?.allowMobileDataDownloads == true
        summary.redownloadableItemIds.forEach { itemId ->
            libraryRepository.getById(itemId)?.let { item ->
                libraryRepository.update(
                    item.copy(
                        downloadStatus = DownloadStatus.QUEUED,
                        downloadError = null,
                        downloadCancellationRequested = false,
                    ),
                )
            }
            DebridDownloadRetryWorker.enqueueItem(context, itemId, allowMobileData)
        }
    }
}
