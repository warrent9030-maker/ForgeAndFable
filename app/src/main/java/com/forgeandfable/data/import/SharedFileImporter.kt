package com.forgeandfable.data.localimport

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.model.MediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where to go once a shared import finishes. */
sealed interface SharedImportTarget {
    data class Reader(val itemId: Long) : SharedImportTarget
    data class BookDetail(val itemId: Long) : SharedImportTarget
    data object Library : SharedImportTarget
}

sealed interface SharedImportState {
    data object Idle : SharedImportState
    data class Importing(val fileCount: Int, val progress: Float) : SharedImportState
    data class Finished(val target: SharedImportTarget?, val message: String?) : SharedImportState
}

/**
 * Imports files another app hands over through "Open with" or "Share".
 *
 * The copy starts at once, in the app's scope, while the sender's temporary
 * read grant is held; no persistable permission is taken, because the files
 * are copied into the library and the originals are never read again. A grant
 * that ends mid-copy fails that file with a message instead of crashing.
 */
@Singleton
class SharedFileImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importLocalFiles: ImportLocalFilesUseCase,
    private val libraryRepository: LibraryRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<SharedImportState>(SharedImportState.Idle)
    val state: StateFlow<SharedImportState> = _state.asStateFlow()

    fun import(request: SharedFileRequest.Import) {
        if (_state.value is SharedImportState.Importing) return
        _state.value = SharedImportState.Importing(request.uris.size, 0f)
        scope.launch {
            val (accepted, rejected) = withContext(Dispatchers.IO) { screen(request.uris) }
            val summary = if (accepted.isEmpty()) {
                LocalImportSummary(0, 0, emptyList())
            } else {
                runCatching {
                    importLocalFiles(accepted) { progress ->
                        _state.value = SharedImportState.Importing(request.uris.size, progress)
                    }
                }.getOrElse { error ->
                    LocalImportSummary(0, 0, listOf(error.message ?: "Import failed"))
                }
            }
            _state.value = SharedImportState.Finished(
                target = targetFor(summary.itemIds),
                message = messageFor(summary, rejected),
            )
        }
    }

    /** Clears a finished import once the screen has acted on it. */
    fun acknowledge() {
        if (_state.value is SharedImportState.Finished) _state.value = SharedImportState.Idle
    }

    /** Splits the shared URIs into ones to import and messages for the ones refused. */
    private fun screen(uris: List<String>): Pair<List<Uri>, List<String>> {
        val accepted = mutableListOf<Uri>()
        val rejected = mutableListOf<String>()
        uris.map(Uri::parse).forEach { uri ->
            if (uri.scheme.equals("file", ignoreCase = true)) {
                val path = uri.path?.let { runCatching { File(it).canonicalPath }.getOrNull() }
                if (path == null || !SharedFileIntent.isAllowedFilePath(path, context.applicationInfo.dataDir)) {
                    rejected += "${uri.lastPathSegment ?: "File"} can't be imported from that location."
                    return@forEach
                }
            }
            val name = runCatching { displayName(uri) }.getOrNull()
            if (name == null) {
                rejected += "${uri.lastPathSegment ?: "A file"} could not be read. Try sharing it again."
                return@forEach
            }
            val type = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            if (SharedFileIntent.formatFor(name, type) == null) {
                rejected += SharedFileIntent.unsupportedMessage(name)
            } else {
                accepted += uri
            }
        }
        return accepted to rejected
    }

    private fun displayName(uri: Uri): String {
        if (uri.scheme.equals("content", ignoreCase = true)) {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && index >= 0) {
                    cursor.getString(index)?.takeIf { it.isNotBlank() }?.let { return it }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "file"
    }

    private suspend fun targetFor(itemIds: List<Long>): SharedImportTarget? = when {
        itemIds.isEmpty() -> null
        itemIds.distinct().size > 1 -> SharedImportTarget.Library
        else -> {
            val id = itemIds.first()
            val item = libraryRepository.getById(id)
            if (item?.mediaType == MediaType.EBOOK) SharedImportTarget.Reader(id) else SharedImportTarget.BookDetail(id)
        }
    }

    private fun messageFor(summary: LocalImportSummary, rejected: List<String>): String? {
        val parts = mutableListOf<String>()
        if (summary.importedCount > 0) {
            parts += if (summary.importedCount == 1) "Imported 1 book" else "Imported ${summary.importedCount} books"
        }
        if (summary.duplicateCount > 0) {
            parts += if (summary.importedCount == 0) "Already in your library" else "${summary.duplicateCount} already there"
        }
        val problems = rejected + summary.failures
        return when {
            problems.isEmpty() -> parts.joinToString(", ").takeIf { it.isNotEmpty() }
            parts.isEmpty() && problems.size == 1 -> problems.single()
            else -> (parts + problems.take(2)).joinToString(". ") +
                if (problems.size > 2) " (and ${problems.size - 2} more)" else ""
        }
    }
}
