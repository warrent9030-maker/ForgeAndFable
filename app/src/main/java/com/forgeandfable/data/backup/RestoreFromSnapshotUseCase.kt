package com.forgeandfable.data.backup

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Restores the library from the copy the app made for itself.
 *
 * This is the path a user takes on a new phone: Android restored the snapshot
 * file because it lives in an included directory, the database did not come
 * across because it is excluded, and the shelf is empty until this runs.
 */
@Singleton
class RestoreFromSnapshotUseCase @Inject constructor(
    private val store: LibrarySnapshotStore,
    private val importUseCase: BackupImportUseCase,
    private val redownloadQueue: RestoredDownloadQueue,
    private val autoBackup: AutoBackupUseCase,
) {
    suspend fun restore(): Result<BackupImportSummary> = runCatching {
        val encoded = store.readEncoded()
            ?: error("This device no longer holds an automatic backup of your library.")
        val summary = importUseCase.restoreSnapshot(encoded)
        redownloadQueue.enqueue(summary)
        // The library is non-empty now, so this replaces the snapshot with one built
        // from the restored rows rather than leaving the pre-restore copy in place.
        autoBackup.refresh(force = true)
        summary
    }
}
