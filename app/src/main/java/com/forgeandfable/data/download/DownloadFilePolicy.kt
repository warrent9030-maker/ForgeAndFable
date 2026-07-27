package com.forgeandfable.data.download

import java.io.File

/** Pure file-system rules shared by the downloader and unit tests. */
object DownloadFilePolicy {
    fun sanitizeFileName(fileNameHint: String): String =
        fileNameHint
            .replace(Regex("""[^\w\-.]+"""), "_")
            .trim('_')
            .let { sanitized ->
                // `.` and `..` are path components, not safe filenames. Treat them
                // like any other blank/invalid hint so an external source cannot
                // address the downloads directory or its parent.
                sanitized.takeUnless { it.isBlank() || it == "." || it == ".." }
                    ?: "download"
            }

    /**
     * Returns a deterministic, unused destination without overwriting a completed file.
     * The caller writes to a temporary sibling and commits it only after validation.
     */
    fun nextAvailableTarget(directory: File, fileNameHint: String): File {
        val safeName = sanitizeFileName(fileNameHint)
        return nextAvailableTargetForSafeName(directory, safeName)
    }

    /** Same collision policy for a name that has already been sanitised. */
    fun nextAvailableTargetForSafeName(directory: File, safeName: String): File {
        val first = File(directory, safeName)
        if (!first.exists()) return first

        val extensionStart = safeName.lastIndexOf('.').takeIf { it > 0 } ?: safeName.length
        val stem = safeName.substring(0, extensionStart)
        val extension = safeName.substring(extensionStart)
        var suffix = 2
        while (true) {
            val candidate = File(directory, "$stem ($suffix)$extension")
            if (!candidate.exists()) return candidate
            suffix++
        }
    }

    fun isValidCompletedFile(file: File): Boolean = file.isFile && file.length() > 0L
}
