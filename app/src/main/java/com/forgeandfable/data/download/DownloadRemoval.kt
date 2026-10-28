package com.forgeandfable.data.download

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.storage.ManagedStorageRoots
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Whether a book's local files may be removed while the book itself stays. */
sealed interface DownloadRemovalEligibility {
    /** App-managed debrid download; [paths] are the files that would go. */
    data class Removable(val paths: List<String>) : DownloadRemovalEligibility

    /** A copy of a file the user imported. It cannot be downloaded again, so it is never offered. */
    data object Imported : DownloadRemovalEligibility

    /** A transfer is running, paused or queued, or another job holds the item. */
    data object Busy : DownloadRemovalEligibility

    /** Nothing on this device, or files outside the app's download folder. */
    data object NotRemovable : DownloadRemovalEligibility
}

object DownloadRemovalPolicy {
    private val inFlight = setOf(
        DownloadStatus.DOWNLOADING,
        DownloadStatus.PAUSED,
        DownloadStatus.QUEUED,
        DownloadStatus.WAITING,
    )

    fun eligibility(
        item: LibraryItemEntity,
        downloadsRoot: File,
        importsRoot: File,
        isLocked: Boolean,
    ): DownloadRemovalEligibility {
        val paths = localPaths(item)
        if (paths.isEmpty()) return DownloadRemovalEligibility.NotRemovable
        if (paths.any { isInside(it, importsRoot) }) return DownloadRemovalEligibility.Imported
        if (item.downloadStatus in inFlight || item.downloadCancellationRequested || isLocked) {
            return DownloadRemovalEligibility.Busy
        }
        if (!hasDebridIdentity(item)) return DownloadRemovalEligibility.NotRemovable
        if (!paths.all { isInside(it, downloadsRoot) }) return DownloadRemovalEligibility.NotRemovable
        return DownloadRemovalEligibility.Removable(paths)
    }

    /**
     * The row remembers a debrid transfer, so the book can be streamed or
     * downloaded again after its files are gone.
     */
    fun hasDebridIdentity(item: LibraryItemEntity): Boolean =
        item.torBoxTorrentId != null ||
            !item.realDebridTorrentId.isNullOrBlank() ||
            item.source == ContentSource.TORBOX ||
            item.source == ContentSource.REAL_DEBRID ||
            DebridAudioParts.decode(item.torBoxAudioParts).isNotEmpty()

    fun localPaths(item: LibraryItemEntity): List<String> = buildList {
        item.localFilePath?.takeIf { it.isNotBlank() }?.let(::add)
        addAll(DebridAudioParts.decodeLocalPaths(item.localPartPaths))
        addAll(DebridAudioParts.decode(item.torBoxAudioParts).mapNotNull { it.localPath })
    }.filter { it.isNotBlank() }.distinct()

    /**
     * The row once its files are gone: no local paths, status back to NONE,
     * remote parts kept for streaming. Everything else, including the debrid
     * identity and isFinished, is untouched. Progress, bookmarks, highlights
     * and collections live in other tables and are not written at all.
     */
    fun afterRemoval(item: LibraryItemEntity): LibraryItemEntity = item.copy(
        downloadStatus = DownloadStatus.NONE,
        localFilePath = null,
        localPartPaths = null,
        localPartDurationsMs = null,
        torBoxAudioParts = DebridAudioParts.decode(item.torBoxAudioParts)
            .map { it.copy(localPath = null) }
            .takeIf { it.isNotEmpty() }
            ?.let(DebridAudioParts::encode),
        downloadError = null,
        downloadProgress = 0f,
        retryCount = 0,
    )

    /**
     * Deletes [item]'s files if it is [DownloadRemovalEligibility.Removable],
     * then saves [afterRemoval] through [save]. Only [downloadsRoot] is ever
     * passed to the deleter, so nothing outside it can go.
     */
    suspend fun remove(
        item: LibraryItemEntity,
        downloadsRoot: File,
        importsRoot: File,
        isLocked: Boolean,
        save: suspend (LibraryItemEntity) -> Unit,
    ): DownloadRemovalResult {
        val eligibility = eligibility(item, downloadsRoot, importsRoot, isLocked)
        val removable = eligibility as? DownloadRemovalEligibility.Removable
            ?: return DownloadRemovalResult.Refused(eligibility)
        val bytes = removable.paths.sumOf { File(it).takeIf(File::isFile)?.length() ?: 0L }
        ManagedDownloadCleanup.deleteManagedPaths(removable.paths, listOf(downloadsRoot))
        if (removable.paths.any { File(it).exists() }) {
            return DownloadRemovalResult.Failed("Some downloaded files could not be removed")
        }
        save(afterRemoval(item))
        return DownloadRemovalResult.Removed(bytes)
    }

    /** Auto-removal runs only with the setting on and only for books that just finished. */
    fun shouldAutoRemove(settingOn: Boolean, item: LibraryItemEntity): Boolean =
        settingOn && item.isFinished

    private fun isInside(path: String, root: File): Boolean {
        val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return false
        val base = runCatching { root.canonicalFile }.getOrNull() ?: return false
        return file.parentFile != null && file.toPath().startsWith(base.toPath())
    }
}

/** "Remove downloads when finished", off unless the user turns it on. */
class DownloadRemovalPreferences internal constructor(private val preferences: SharedPreferences) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    var removeWhenFinished: Boolean
        get() = preferences.getBoolean(KEY_REMOVE_WHEN_FINISHED, false)
        set(value) = preferences.edit { putBoolean(KEY_REMOVE_WHEN_FINISHED, value) }

    companion object {
        const val FILE = "download_removal"
        const val KEY_REMOVE_WHEN_FINISHED = "remove_when_finished"
    }
}

sealed interface DownloadRemovalResult {
    data class Removed(val bytesFreed: Long) : DownloadRemovalResult
    data class Refused(val reason: DownloadRemovalEligibility) : DownloadRemovalResult
    data class Failed(val message: String) : DownloadRemovalResult
}

/**
 * Deletes a book's downloaded files and keeps the book: its row, progress,
 * bookmarks, highlights, collections and debrid identity all stay, so it can
 * be streamed or downloaded again.
 */
@Singleton
class DownloadRemover @Inject constructor(
    @ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
) {
    private val downloadsRoot get() = ManagedStorageRoots.downloads(context.filesDir)
    private val importsRoot get() = ManagedStorageRoots.imports(context.filesDir)

    fun eligibility(item: LibraryItemEntity): DownloadRemovalEligibility =
        DownloadRemovalPolicy.eligibility(
            item = item,
            downloadsRoot = downloadsRoot,
            importsRoot = importsRoot,
            isLocked = DebridDownloadLocks.isLocked(item.id),
        )

    /** Bytes [remove] would free, or null when the book is not eligible. */
    suspend fun removableBytes(item: LibraryItemEntity): Long? = withContext(Dispatchers.IO) {
        (eligibility(item) as? DownloadRemovalEligibility.Removable)
            ?.paths
            ?.sumOf { File(it).takeIf(File::isFile)?.length() ?: 0L }
    }

    suspend fun remove(itemId: Long): DownloadRemovalResult = withContext(Dispatchers.IO) {
        // Held for the whole removal so a download cannot start on this book
        // halfway through, and a running one makes this refuse instead.
        if (!DebridDownloadLocks.tryAcquire(itemId)) {
            return@withContext DownloadRemovalResult.Refused(DownloadRemovalEligibility.Busy)
        }
        try {
            val item = libraryRepository.getById(itemId)
                ?: return@withContext DownloadRemovalResult.Refused(DownloadRemovalEligibility.NotRemovable)
            DownloadRemovalPolicy.remove(
                item = item,
                downloadsRoot = downloadsRoot,
                importsRoot = importsRoot,
                isLocked = false,
                save = libraryRepository::update,
            )
        } finally {
            DebridDownloadLocks.release(itemId)
        }
    }
}
