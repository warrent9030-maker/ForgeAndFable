package com.forgeandfable.data.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Owns the snapshot file inside the app's own storage: where it lives, when it
 * is stale, and whether a fresh export is allowed to replace it.
 *
 * The rules that decide *when* to write and *whether* to write are pure and
 * tested separately ([AutoBackupPolicy]); this is only the file and the cache
 * that keeps a library emission from re-decoding it.
 */
@Singleton
class LibrarySnapshotStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val directory = File(context.filesDir, LibrarySnapshotFiles.DIRECTORY_NAME)

    private var cachedKey: Pair<Long, Long>? = null
    private var cachedSummary: SnapshotSummary? = null

    /** The current snapshot's shape, or null when this device has none. */
    suspend fun latest(): SnapshotSummary? = withContext(Dispatchers.IO) {
        val file = LibrarySnapshotFiles.file(directory)
        if (!file.isFile) {
            cachedKey = null
            cachedSummary = null
            return@withContext null
        }
        val key = file.length() to file.lastModified()
        if (key == cachedKey) return@withContext cachedSummary
        val summary = LibrarySnapshotFiles.summary(directory)
        cachedKey = if (summary == null) null else key
        cachedSummary = summary
        summary
    }

    /** The snapshot exactly as it would be written to a file list, for restoring. */
    suspend fun readEncoded(): String? = withContext(Dispatchers.IO) {
        LibrarySnapshotFiles.read(directory)
    }

    suspend fun write(encoded: String, summary: SnapshotSummary): SnapshotSummary =
        withContext(Dispatchers.IO) {
            val file = LibrarySnapshotFiles.write(directory, encoded)
            cachedKey = file.length() to file.lastModified()
            cachedSummary = summary
            summary
        }

    suspend fun clear() = withContext(Dispatchers.IO) {
        LibrarySnapshotFiles.clear(directory)
        cachedKey = null
        cachedSummary = null
    }
}
