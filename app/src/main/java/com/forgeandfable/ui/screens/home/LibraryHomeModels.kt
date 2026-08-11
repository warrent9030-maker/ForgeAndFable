package com.forgeandfable.ui.screens.home

import android.content.Context
import android.content.SharedPreferences
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.download.DownloadProgressDisplay
import com.forgeandfable.domain.model.DownloadStatus

/** The persisted browse scope for the Library grid. */
enum class LibraryFinishedFilter(val persistedValue: String, val label: String) {
    ALL("all", "All"),
    IN_PROGRESS("in_progress", "In progress"),
    FINISHED("finished", "Finished");

    companion object {
        fun fromPersisted(value: String?): LibraryFinishedFilter =
            entries.firstOrNull { it.persistedValue == value } ?: ALL
    }
}

fun LibraryWithProgress.isFinishedForLibrary(): Boolean =
    item.isFinished || progress?.isCompleted == true

fun List<LibraryWithProgress>.filterForLibrary(
    filter: LibraryFinishedFilter,
): List<LibraryWithProgress> = when (filter) {
    LibraryFinishedFilter.ALL -> this
    LibraryFinishedFilter.IN_PROGRESS -> filter { !it.isFinishedForLibrary() && it.progress != null }
    LibraryFinishedFilter.FINISHED -> filter { it.isFinishedForLibrary() }
}

/** Stable, data-backed ordering used by the Library Overview section. */
fun List<LibraryWithProgress>.recentlyAdded(limit: Int = 5): List<LibraryWithProgress> =
    sortedByDescending { it.item.addedAt }.take(limit)

fun List<LibraryWithProgress>.recentlyPlayed(limit: Int = 5): List<LibraryWithProgress> =
    filter { it.item.lastOpenedAt != null }
        .sortedByDescending { it.item.lastOpenedAt }
        .take(limit)

fun List<LibraryWithProgress>.activeDownloads(limit: Int = 5): List<LibraryWithProgress> =
    filter { it.item.downloadStatus in setOf(DownloadStatus.QUEUED, DownloadStatus.WAITING, DownloadStatus.READY, DownloadStatus.DOWNLOADING) }
        .sortedByDescending { it.item.addedAt }
        .take(limit)

/** Whole-percent transfer progress; see [DownloadProgressDisplay] for the rule. */
fun downloadPercentOrNull(item: LibraryItemEntity): Int? =
    DownloadProgressDisplay.percentOrNull(item.downloadStatus, item.downloadProgress)

/** Focused store; no Room schema or migration is involved. */
class LibraryFilterPreferences(private val preferences: SharedPreferences) {
    fun read(): LibraryFinishedFilter = LibraryFinishedFilter.fromPersisted(
        preferences.getString(KEY, null),
    )

    fun write(filter: LibraryFinishedFilter) {
        preferences.edit().putString(KEY, filter.persistedValue).apply()
    }

    companion object {
        const val KEY = "library_finished_filter"
        const val FILE = "library_preferences"
        fun from(context: Context): LibraryFilterPreferences = LibraryFilterPreferences(
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE),
        )
    }
}
