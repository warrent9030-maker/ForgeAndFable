package com.forgeandfable.data.backup

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the automatic copy is worth rewriting, and when it has to be left alone.
 */
class AutoBackupPolicyTest {

    private val now = 1_763_000_000_000L

    @Test
    fun `a device with no snapshot writes one immediately`() {
        assertTrue(AutoBackupPolicy.isDue(existing = null, now = now))
    }

    @Test
    fun `a fresh snapshot is left alone so reading does not rewrite it every tick`() {
        val summary = SnapshotSummary(exportedAt = now - TimeUnit.MINUTES.toMillis(1), libraryItemCount = 40)

        assertFalse(AutoBackupPolicy.isDue(summary, now))
    }

    @Test
    fun `a stale snapshot is rewritten`() {
        val stale = SnapshotSummary(
            exportedAt = now - AutoBackupPolicy.REFRESH_INTERVAL_MS - 1,
            libraryItemCount = 40,
        )

        assertTrue(AutoBackupPolicy.isDue(stale, now))
    }

    @Test
    fun `a clock that jumped forward does not freeze the refresh`() {
        val future = SnapshotSummary(exportedAt = now + TimeUnit.DAYS.toMillis(1), libraryItemCount = 40)

        assertTrue(AutoBackupPolicy.isDue(future, now))
    }

    /**
     * The rule that keeps a restored phone recoverable: its database is empty
     * and the snapshot is the only copy left, so an empty export must never
     * replace it.
     */
    @Test
    fun `an empty library never overwrites a snapshot`() {
        val existing = SnapshotSummary(exportedAt = now, libraryItemCount = 40)

        assertFalse(AutoBackupPolicy.shouldReplace(existing, libraryItemCount = 0))
    }

    @Test
    fun `a first snapshot is written as soon as the shelf holds a book`() {
        assertTrue(AutoBackupPolicy.shouldReplace(existing = null, libraryItemCount = 1))
        assertFalse(AutoBackupPolicy.shouldReplace(existing = null, libraryItemCount = 0))
    }

    /**
     * The failure the restore prompt has to survive: on a restored phone the
     * user imports one book before restoring, and a partial library must not
     * replace the copy of the forty books it was about to bring back.
     */
    @Test
    fun `a shelf that has not caught up with the snapshot never replaces it`() {
        val carried = SnapshotSummary(exportedAt = now - TimeUnit.DAYS.toMillis(3), libraryItemCount = 40)

        assertFalse(AutoBackupPolicy.shouldReplace(carried, libraryItemCount = 1))
        assertFalse(AutoBackupPolicy.shouldReplace(carried, libraryItemCount = 39))
    }

    @Test
    fun `a shelf that has caught up with or passed the snapshot replaces it`() {
        val carried = SnapshotSummary(exportedAt = now - TimeUnit.DAYS.toMillis(3), libraryItemCount = 40)

        assertTrue("a restore lands the same count", AutoBackupPolicy.shouldReplace(carried, 40))
        assertTrue("new books are captured", AutoBackupPolicy.shouldReplace(carried, 41))
    }

    @Test
    fun `a snapshot larger than the importer can read is not written`() {
        assertFalse(AutoBackupPolicy.fitsWithinImportLimit(0))
        assertTrue(AutoBackupPolicy.fitsWithinImportLimit(2_000_000))
        assertFalse(AutoBackupPolicy.fitsWithinImportLimit(AutoBackupPolicy.MAX_SNAPSHOT_CHARS + 1))
    }
}
