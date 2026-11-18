package com.forgeandfable.data.backup

import java.io.File
import java.io.Reader
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The file that carries a library across a device change.
 *
 * It sits directly under `filesDir`, where the backup rules exclude nothing, so
 * Android's automatic cloud backup and device transfer both pick it up. Its
 * contents are the manual-export payload after [BackupSanitizer], which is the
 * whole point: the Room database itself stays out of device backup because it
 * holds local file paths, provider URLs and scraper definitions, and this
 * carries the part a user cannot re-create instead — what they own, where they
 * were, and how they organised it.
 *
 * Free of Android types so the write and read paths are tested on the JVM.
 */
object LibrarySnapshotFiles {
    const val DIRECTORY_NAME = "library-snapshot"

    const val FILE_NAME = "library-snapshot.json.gz"

    private const val TEMPORARY_FILE_NAME = "$FILE_NAME.tmp"

    /** Matches the import ceiling; a snapshot past it is treated as damaged. */
    private const val MAX_TEXT_CHARS = 25 * 1024 * 1024

    fun file(directory: File): File = File(directory, FILE_NAME)

    /**
     * Replaces the snapshot in one step. Android copies files while the app is
     * not running, so a reader must never see a half-written one: the bytes go
     * to a temporary file first and are renamed into place.
     */
    fun write(directory: File, encoded: String): File {
        directory.mkdirs()
        val temporary = File(directory, TEMPORARY_FILE_NAME)
        GZIPOutputStream(temporary.outputStream().buffered()).use { stream ->
            stream.write(encoded.toByteArray(Charsets.UTF_8))
        }
        val target = file(directory)
        if (!temporary.renameTo(target)) {
            temporary.copyTo(target, overwrite = true)
            temporary.delete()
        }
        return target
    }

    /** The snapshot's JSON text, or null when there is no readable snapshot. */
    fun read(directory: File): String? {
        val file = file(directory)
        if (!file.isFile) return null
        return runCatching {
            GZIPInputStream(file.inputStream().buffered()).bufferedReader().use { reader ->
                reader.readTextLimited(MAX_TEXT_CHARS)
            }
        }.getOrNull()
    }

    fun summary(directory: File): SnapshotSummary? {
        val file = file(directory)
        if (!file.isFile) return null
        val decoded = read(directory)?.let { raw ->
            runCatching { BackupJsonCodec.decodeFile(raw) }.getOrNull()
        } ?: return null
        val itemCount = decoded.payload.libraryItems.size
        if (itemCount <= 0) return null
        return SnapshotSummary(
            exportedAt = decoded.manifest.exportedAt,
            libraryItemCount = itemCount,
            byteSize = file.length(),
        )
    }

    fun clear(directory: File) {
        file(directory).delete()
        File(directory, TEMPORARY_FILE_NAME).delete()
    }

    private fun Reader.readTextLimited(limit: Int): String {
        val output = StringBuilder(minOf(limit, 64 * 1024))
        val buffer = CharArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            require(output.length + read <= limit) { "Snapshot expands beyond the allowed size" }
            output.append(buffer, 0, read)
        }
        return output.toString()
    }
}

/**
 * What the restore prompt needs to know about the snapshot on this device, and
 * what [AutoBackupPolicy] compares a fresh export against.
 */
data class SnapshotSummary(
    val exportedAt: Long,
    val libraryItemCount: Int,
    val byteSize: Long = 0L,
)
