package com.forgeandfable.data.storage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

object ManagedStorageRoots {
    const val DOWNLOADS = "downloads"
    const val IMPORTS = "imports"

    /**
     * Cover images the user picked from the device, copied here so the choice
     * survives the one-shot read grant on the picker's `content://` URI.
     *
     * Intentionally absent from `file_paths.xml`: unlike `downloads/` and
     * `imports/`, nothing shares artwork outward, so it stays outside the
     * FileProvider boundary.
     */
    const val ARTWORK = "artwork"

    fun downloads(filesDir: File): File = File(filesDir, DOWNLOADS)

    fun imports(filesDir: File): File = File(filesDir, IMPORTS)

    fun artwork(filesDir: File): File = File(filesDir, ARTWORK)
}

@Singleton
class StorageManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun totalDownloadSizeBytes(): Long = withContext(Dispatchers.IO) {
        downloadsDir().walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    suspend fun fileSizeBytes(absolutePath: String?): Long = withContext(Dispatchers.IO) {
        absolutePath?.let(::File)?.takeIf { it.exists() && it.isFile }?.length() ?: 0L
    }

    fun fileExists(absolutePath: String): Boolean =
        File(absolutePath).let { it.exists() && it.isFile }

    suspend fun deleteFile(absolutePath: String?): Boolean = withContext(Dispatchers.IO) {
        val file = absolutePath?.let(::File) ?: return@withContext true
        if (!file.exists()) true else file.delete()
    }

    suspend fun deleteFiles(paths: List<String?>): Boolean = withContext(Dispatchers.IO) {
        paths.all { path ->
            val file = path?.let(::File)
            file == null || !file.exists() || file.delete()
        }
    }

    suspend fun deleteAllDownloads(): Boolean = withContext(Dispatchers.IO) {
        val dir = downloadsDir()
        if (!dir.exists()) return@withContext true
        dir.listFiles()?.all { file -> file.deleteRecursively() } ?: true
    }

    suspend fun countFiles(): Int = withContext(Dispatchers.IO) {
        downloadsDir().walkTopDown().count { it.isFile }
    }

    private fun downloadsDir(): File = ManagedStorageRoots.downloads(context.filesDir).apply { mkdirs() }
}
