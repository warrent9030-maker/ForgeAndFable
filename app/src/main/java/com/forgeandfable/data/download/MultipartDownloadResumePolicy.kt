package com.forgeandfable.data.download

import com.forgeandfable.data.repository.DebridAudioPart
import java.io.File

/**
 * Reconciles the remote parts of a multipart audiobook with the part files that were
 * committed by an earlier attempt.  Multipart transfers are deliberately resumable:
 * losing a connection while part 18 is downloading must not make parts 1-17 start again.
 */
object MultipartDownloadResumePolicy {
    data class State(
        val parts: List<DebridAudioPart>,
        val completedCount: Int,
    ) {
        val isComplete: Boolean get() = completedCount == parts.size
    }

    fun reconcile(
        remoteParts: List<DebridAudioPart>,
        savedParts: List<DebridAudioPart>,
        downloadsDirectory: File,
    ): State {
        val savedById = savedParts
            .asSequence()
            .filter { it.id > 0 && isValidManagedFile(it.localPath, downloadsDirectory) }
            .associateBy { it.id }
        val reconciled = remoteParts.map { remote ->
            val saved = savedById[remote.id]
            if (saved == null) {
                remote.copy(downloadUrl = null, localPath = null)
            } else {
                remote.copy(
                    // Provider URLs are always resolved afresh. The saved identity is limited
                    // to the file ID and the validated local path.
                    downloadUrl = null,
                    localPath = saved.localPath,
                )
            }
        }
        return State(
            parts = reconciled,
            completedCount = reconciled.count { it.localPath != null },
        )
    }

    fun isValidManagedFile(path: String?, downloadsDirectory: File): Boolean {
        if (path.isNullOrBlank()) return false
        val root = canonical(downloadsDirectory) ?: return false
        val file = canonical(File(path)) ?: return false
        return file.isFile && file.length() > 0L && file.isInside(root)
    }

    private fun canonical(file: File): File? = runCatching { file.canonicalFile }.getOrNull()

    private fun File.isInside(root: File): Boolean =
        parentFile != null && toPath().startsWith(root.toPath())
}
