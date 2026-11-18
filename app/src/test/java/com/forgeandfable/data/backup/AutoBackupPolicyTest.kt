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
        assertFalse(AutoBackupPolicy.shouldWrite(libraryItemCount = 0))
        assertTrue(AutoBackupPolicy.shouldWrite(libraryItemCount = 1))
    }

    @Test
    fun `a snapshot larger than the importer can read is not written`() {
        assertFalse(AutoBackupPolicy.fitsWithinImportLimit(0))
        assertTrue(AutoBackupPolicy.fitsWithinImportLimit(2_000_000))
        assertFalse(AutoBackupPolicy.fitsWithinImportLimit(AutoBackupPolicy.MAX_SNAPSHOT_CHARS + 1))
    }
}
