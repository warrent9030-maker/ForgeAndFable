package com.forgeandfable.data.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import java.io.File

/** Deletes only app-owned downloads; imported/user-owned paths are never touched. */
object ManagedDownloadCleanup {
    fun deleteFilesForItem(item: LibraryItemEntity, downloadsDirectory: File): Int {
        val managedRoot = canonical(downloadsDirectory) ?: return 0
        val paths = buildSet {
            item.localFilePath?.takeIf { it.isNotBlank() }?.let(::add)
            addAll(DebridAudioParts.decodeLocalPaths(item.localPartPaths))
            addAll(DebridAudioParts.decode(item.torBoxAudioParts).mapNotNull { it.localPath })
        }
        return deleteManagedPaths(paths, managedRoot)
    }

    fun deleteManagedPaths(paths: Iterable<String>, downloadsDirectory: File): Int {
        val managedRoot = canonical(downloadsDirectory) ?: return 0
        return paths
            .map(::File)
            .distinctBy { canonical(it)?.path ?: it.absolutePath }
            .count { candidate ->
                val file = canonical(candidate) ?: return@count false
                file.isFile && file.isInside(managedRoot) && file.delete()
            }
    }

    private fun canonical(file: File): File? = runCatching { file.canonicalFile }.getOrNull()

    private fun File.isInside(root: File): Boolean =
        parentFile != null && toPath().startsWith(root.toPath())
}
