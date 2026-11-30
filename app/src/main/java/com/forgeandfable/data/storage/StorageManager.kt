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

    /**
     * Bytes held by books on this device: downloads plus imported files.
     * Counting downloads alone showed "0 B used" for a library of imports
     * (WAR-48).
     */
    fun bookBytes(filesDir: File): Long =
        listOf(downloads(filesDir), imports(filesDir)).sumOf(::bytesUnder)

    /**
     * A book whose files are all copies of something the user imported. Those
     * can't be downloaded again, so storage screens never offer to delete them.
     */
    fun isImported(paths: List<String>, filesDir: File): Boolean {
        if (paths.isEmpty()) return false
        val root = runCatching { imports(filesDir).canonicalFile.toPath() }.getOrNull() ?: return false
        return paths.all { path ->
            runCatching { File(path).canonicalFile.toPath().startsWith(root) }.getOrDefault(false)
        }
    }

    /**
     * Files in the downloads folder that no library item points at, such as
     * an earlier copy left behind when a book was downloaded again. Unfinished
     * `.part` files are left out: they belong to a transfer.
     */
    fun unlinkedDownloads(filesDir: File, linkedPaths: Collection<String>): List<File> {
        val linked = linkedPaths.mapNotNull { runCatching { File(it).canonicalPath }.getOrNull() }.toSet()
        return downloads(filesDir).walkTopDown()
            .filter { it.isFile && !(it.name.startsWith(".") && it.name.endsWith(".part")) }
            .filter { file -> runCatching { file.canonicalPath }.getOrNull() !in linked }
            .toList()
    }

    fun bytesUnder(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

@Singleton
class StorageManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** Everything the Storage screen lists: downloaded and imported books. */
    suspend fun totalBookSizeBytes(): Long = withContext(Dispatchers.IO) {
        ManagedStorageRoots.bookBytes(context.filesDir)
    }

    /** Path and size of each file in the downloads folder that no book points at. */
    suspend fun unlinkedDownloads(linkedPaths: Collection<String>): List<Pair<String, Long>> = withContext(Dispatchers.IO) {
        ManagedStorageRoots.unlinkedDownloads(context.filesDir, linkedPaths).map { it.absolutePath to it.length() }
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
