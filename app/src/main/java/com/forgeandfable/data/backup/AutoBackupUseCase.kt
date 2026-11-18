package com.forgeandfable.data.backup

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the snapshot that Android's own backup carries up to date.
 *
 * Android copies app files while the app is closed, so nothing here can run at
 * backup time; the work is done while the app is in use instead. [refresh] is
 * cheap to call often — it stats the snapshot first and only exports when
 * [AutoBackupPolicy] says the copy is stale — which is what lets the caller
 * simply ask on every library change.
 *
 * A failed export returns the snapshot that is already there. Losing the next
 * fifteen minutes of progress is a bad afternoon; failing the user's import
 * because a snapshot could not be written would be a lost library.
 */
@Singleton
class AutoBackupUseCase @Inject constructor(
    private val exportUseCase: BackupExportUseCase,
    private val store: LibrarySnapshotStore,
) {
    suspend fun refresh(
        force: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ): SnapshotSummary? {
        val existing = store.latest()
        if (!force && !AutoBackupPolicy.isDue(existing, now)) return existing
        return runCatching {
            val file = exportUseCase.createBackupFile()
            val itemCount = file.payload.libraryItems.size
            if (!AutoBackupPolicy.shouldReplace(existing, itemCount)) return@runCatching existing
            val encoded = BackupJsonCodec.encodeFile(file)
            if (!AutoBackupPolicy.fitsWithinImportLimit(encoded.length)) return@runCatching existing
            store.write(
                encoded = encoded,
                summary = SnapshotSummary(
                    exportedAt = file.manifest.exportedAt,
                    libraryItemCount = itemCount,
                ),
            )
        }.getOrDefault(existing)
    }
}
