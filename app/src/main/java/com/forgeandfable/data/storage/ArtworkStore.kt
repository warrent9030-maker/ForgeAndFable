package com.forgeandfable.data.storage

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies user-picked cover images into app-private storage.
 *
 * The system picker hands back a `content://` URI carrying a read grant that
 * dies with the activity, so the URI itself cannot be persisted as a cover.
 * Copying the bytes keeps the app local-first — the artwork is as durable as the
 * book row that points at it, with no dependency on the source document
 * surviving on the device.
 */
@Singleton
class ArtworkStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * Refuses anything larger than this. Cover art is small; a multi-megabyte
     * pick is a mis-selected photo or video and copying it wastes app storage
     * the user cannot easily reclaim.
     */
    private val maxBytes = 8L * 1024 * 1024

    /**
     * Imports [source] as the cover for [itemId] and returns a `file://` URI, or
     * null when the image could not be read or was too large.
     *
     * Each import writes a new file stamped with the current time rather than
     * overwriting the previous one, so a cover already decoded into the image
     * loader's cache is never swapped out underneath it. [deleteLocal] cleans up
     * the superseded file once the new URL is saved.
     */
    suspend fun import(itemId: Long, source: Uri): String? = withContext(Dispatchers.IO) {
        val extension = extensionFor(source)
        val target = File(artworkDir(), "cover-$itemId-${System.currentTimeMillis()}.$extension")
        val copied = runCatching {
            context.contentResolver.openInputStream(source)?.use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@runCatching null
            target
        }.getOrNull()

        if (copied == null || !copied.isFile || copied.length() == 0L) {
            target.delete()
            return@withContext null
        }
        if (copied.length() > maxBytes) {
            copied.delete()
            return@withContext null
        }
        Uri.fromFile(copied).toString()
    }

    /**
     * Deletes a previously imported cover. Ignores remote URLs and anything
     * outside the managed artwork directory, so a malformed or hostile value
     * cannot be turned into an arbitrary delete.
     */
    suspend fun deleteLocal(url: String?): Boolean = withContext(Dispatchers.IO) {
        val path = url?.takeIf { it.startsWith("file://") }
            ?.let { runCatching { Uri.parse(it).path }.getOrNull() }
            ?: return@withContext false
        val file = File(path).canonicalFile
        val root = artworkDir().canonicalFile
        if (file.parentFile != root) return@withContext false
        file.delete()
    }

    private fun artworkDir(): File =
        ManagedStorageRoots.artwork(context.filesDir).apply { mkdirs() }

    /**
     * Derives the on-disk extension from the picker's MIME type. The extension
     * is cosmetic — the image loader sniffs the content — so an unrecognised
     * type still gets a usable file rather than a rejection.
     */
    private fun extensionFor(source: Uri): String =
        when (context.contentResolver.getType(source)) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/heic", "image/heif" -> "heic"
            else -> "jpg"
        }
}
