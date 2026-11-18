package com.forgeandfable.data.backup

import java.util.concurrent.TimeUnit

/**
 * When the automatic copy is refreshed, and when it must be left alone.
 *
 * Refresh is throttled rather than event-driven so a reading session, which
 * writes progress every ten seconds, cannot turn into a stream of exports. The
 * empty-library rule is the important one: a phone restored from a backup comes
 * up with an empty database and a good snapshot, which is exactly the state
 * where writing would destroy the only copy of the library.
 */
object AutoBackupPolicy {
    val REFRESH_INTERVAL_MS: Long = TimeUnit.MINUTES.toMillis(15)

    fun isDue(existing: SnapshotSummary?, now: Long): Boolean {
        if (existing == null) return true
        // A snapshot stamped in the future means the clock moved; treat it as stale
        // rather than freezing the refresh for as long as the skew lasts.
        if (existing.exportedAt > now) return true
        return now - existing.exportedAt >= REFRESH_INTERVAL_MS
    }

    /**
     * Whether a fresh export may replace the snapshot already on the device.
     *
     * Growth and same-size always replace. A smaller library does not, and that
     * is the point: a phone restored from a backup starts with an empty database
     * and a snapshot nothing on this device has yet caught up with, so the first
     * book imported there would otherwise overwrite the only copy of the library
     * it was about to restore. Deletions are re-appliable; a replaced recovery
     * copy is not. The user can still replace it deliberately by restoring it
     * first, which makes the two counts match.
     */
    fun shouldReplace(existing: SnapshotSummary?, libraryItemCount: Int): Boolean {
        if (libraryItemCount <= 0) return false
        if (existing == null) return true
        return libraryItemCount >= existing.libraryItemCount
    }

    /**
     * The importer refuses a payload past 25M characters, so a snapshot that
     * reaches this size could not be restored by the app that wrote it. Keeping
     * the previous copy is the better failure: it is still readable.
     */
    const val MAX_SNAPSHOT_CHARS: Int = 20 * 1024 * 1024

    fun fitsWithinImportLimit(charCount: Int): Boolean = charCount in 1..MAX_SNAPSHOT_CHARS
}
