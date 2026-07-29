package com.forgeandfable.data.localimport

import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** File-only policy for staging and atomically committing app-managed imports. */
object LocalImportFilePolicy {
    private const val PART_SUFFIX = ".part"

    fun newPartialFile(importsDir: File, safeName: String): File =
        File(importsDir, ".$safeName.${UUID.randomUUID()}$PART_SUFFIX")

    fun nextAvailableTarget(importsDir: File, safeName: String): File {
        val stem = safeName.substringBeforeLast('.', safeName)
        val extension = safeName.substringAfterLast('.', missingDelimiterValue = "")
            .takeIf { it.isNotBlank() }
            ?.let { ".$it" }
            .orEmpty()
        var candidate = File(importsDir, "$stem$extension")
        var index = 1
        while (candidate.exists()) {
            candidate = File(importsDir, "$stem-$index$extension")
            index++
        }
        return candidate
    }

    fun commitAtomically(partialFile: File, importsDir: File, safeName: String): File =
        synchronized(commitLock) {
            while (true) {
                val target = nextAvailableTarget(importsDir, safeName)
                try {
                    Files.move(
                        partialFile.toPath(),
                        target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                    return@synchronized target
                } catch (_: FileAlreadyExistsException) {
                    // Recompute if another import claimed the target between selection and move.
                }
            }
            error("Unreachable")
        }

    fun cleanUpStalePartials(importsDir: File): Int {
        if (!importsDir.isDirectory) return 0
        return importsDir.listFiles()
            .orEmpty()
            .filter(::isImportPartial)
            .count { it.delete() }
    }

    fun isImportPartial(file: File): Boolean =
        file.isFile && file.name.startsWith('.') && file.name.endsWith(PART_SUFFIX)

    private val commitLock = Any()
}
