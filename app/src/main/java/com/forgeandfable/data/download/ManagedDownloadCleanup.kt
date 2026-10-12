package com.forgeandfable.data.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import java.io.File

/**
 * Deletes a library item's files, but only ones inside directories the app
 * manages. A path that resolves anywhere else is never touched.
 */
object ManagedDownloadCleanup {
    fun deleteFilesForItem(item: LibraryItemEntity, downloadsDirectory: File): Int =
        deleteFilesForItem(item, listOf(downloadsDirectory))

    /**
     * [managedDirectories] are the app-private roots a removed item's files may
     * live in: downloads, and the copies made when the user imports a file.
     * Those copies are the app's own, not the user's originals, so leaving them
     * behind only strands storage the user has no way to reclaim.
     */
    fun deleteFilesForItem(item: LibraryItemEntity, managedDirectories: List<File>): Int {
        val paths = buildSet {
            item.localFilePath?.takeIf { it.isNotBlank() }?.let(::add)
            addAll(DebridAudioParts.decodeLocalPaths(item.localPartPaths))
            addAll(DebridAudioParts.decode(item.torBoxAudioParts).mapNotNull { it.localPath })
        }
        return deleteManagedPaths(paths, managedDirectories)
    }

    fun deleteManagedPaths(paths: Iterable<String>, downloadsDirectory: File): Int =
        deleteManagedPaths(paths, listOf(downloadsDirectory))

    fun deleteManagedPaths(paths: Iterable<String>, managedDirectories: List<File>): Int {
        val managedRoots = managedDirectories.mapNotNull(::canonical)
        if (managedRoots.isEmpty()) return 0
        return paths
            .map(::File)
            .distinctBy { canonical(it)?.path ?: it.absolutePath }
            .count { candidate ->
                val file = canonical(candidate) ?: return@count false
                file.isFile && managedRoots.any { root -> file.isInside(root) } && file.delete()
            }
    }

    private fun canonical(file: File): File? = runCatching { file.canonicalFile }.getOrNull()

    private fun File.isInside(root: File): Boolean =
        parentFile != null && toPath().startsWith(root.toPath())
}
