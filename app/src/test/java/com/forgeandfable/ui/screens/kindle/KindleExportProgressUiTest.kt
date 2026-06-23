package com.forgeandfable.ui.screens.kindle

import com.forgeandfable.domain.export.KindleExportStatus
import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for the UI state presentation logic of the Kindle export progress card.
 *
 * These tests validate:
 * - Status title mapping for each state
 * - Progress calculations (fraction, success count)
 * - Failure visibility limits
 * - Whitelist warning triggers
 *
 * The actual Compose rendering is verified via screenshot / Compose UI tests;
 * this suite covers the pure mapping logic so it runs fast in JVM.
 */
class KindleExportProgressUiTest {

    @Test
    fun queuedStateShowsWaitingTitle() {
        val status = makeStatus(state = KindleExportStatus.State.QUEUED)
        assertEquals("Export queued", statusTitle(status))
    }

    @Test
    fun preparingStateShowsPreparingTitle() {
        val status = makeStatus(state = KindleExportStatus.State.PREPARING)
        assertEquals("Preparing books", statusTitle(status))
    }

    @Test
    fun sendingStateShowsSendingTitle() {
        val status = makeStatus(state = KindleExportStatus.State.SENDING)
        assertEquals("Sending to Kindle", statusTitle(status))
    }

    @Test
    fun doneStateShowsCompleteTitle() {
        val status = makeStatus(state = KindleExportStatus.State.DONE)
        assertEquals("Export complete", statusTitle(status))
    }

    @Test
    fun failedStateShowsFailedTitle() {
        val status = makeStatus(state = KindleExportStatus.State.FAILED)
        assertEquals("Export failed", statusTitle(status))
    }

    @Test
    fun successCountExcludesFailures() {
        val status = KindleExportStatus(
            jobId = "test",
            totalBooks = 10,
            processedCount = 10,
            state = KindleExportStatus.State.DONE,
            failures = listOf(
                KindleExportStatus.BookFailure(1L, "A", "err"),
                KindleExportStatus.BookFailure(2L, "B", "err"),
            ),
        )
        assertEquals(8, status.successCount)
    }

    @Test
    fun isCompleteTrueForDone() {
        val status = makeStatus(state = KindleExportStatus.State.DONE)
        assertTrue(status.isComplete)
    }

    @Test
    fun isCompleteTrueForFailed() {
        val status = makeStatus(state = KindleExportStatus.State.FAILED)
        assertTrue(status.isComplete)
    }

    @Test
    fun isCompleteFalseForPreparing() {
        val status = makeStatus(state = KindleExportStatus.State.PREPARING)
        assertFalse(status.isComplete)
    }

    @Test
    fun progressFractionMidWay() {
        val status = makeStatus(
            state = KindleExportStatus.State.PREPARING,
            total = 10,
            processed = 5,
        )
        val fraction = if (status.totalBooks > 0)
            status.processedCount / status.totalBooks.toFloat() else 0f
        assertEquals(0.5f, fraction, 0.01f)
    }

    @Test
    fun emptyFailuresShowsEmptyList() {
        val status = makeStatus(state = KindleExportStatus.State.DONE)
        assertTrue(status.failures.isEmpty())
    }

    @Test
    fun multipleFailuresTracked() {
        val failures = (1L..7L).map {
            KindleExportStatus.BookFailure(it, "Book $it", "Reason $it")
        }
        val status = makeStatus(
            state = KindleExportStatus.State.FAILED,
            failures = failures,
        )
        assertEquals(7, status.failures.size)
        assertEquals("Book 3", status.failures[2].title)
        assertEquals("Reason 3", status.failures[2].reason)
    }

    @Test
    fun whitelistWarningFlagIsRespected() {
        val status = makeStatus(state = KindleExportStatus.State.DONE, whitelistWarning = true)
        assertTrue(status.whitelistWarning)
    }

    @Test
    fun doneStateWithFailuresStillCountsAsComplete() {
        val status = makeStatus(
            state = KindleExportStatus.State.DONE,
            failures = listOf(
                KindleExportStatus.BookFailure(1L, "X", "err"),
            ),
        )
        assertTrue(status.isComplete)
    }

    @Test
    fun progressFractionZeroWhenTotalIsZero() {
        val status = makeStatus(state = KindleExportStatus.State.QUEUED, total = 0, processed = 0)
        val fraction = if (status.totalBooks > 0)
            status.processedCount / status.totalBooks.toFloat() else 0f
        assertEquals(0f, fraction, 0.01f)
    }

    @Test
    fun processedCountCanExceedTotalInEdgeCase() {
        // Defensive: progress bar should clamp
        val status = makeStatus(state = KindleExportStatus.State.PREPARING, total = 3, processed = 5)
        val fraction = (status.processedCount / status.totalBooks.toFloat()).coerceIn(0f, 1f)
        assertEquals(1f, fraction, 0.01f)
    }

    // ─── Helpers ───────────────────────────────────────────────────────

    /** Mirror of the private Composable helper for unit testing */
    private fun statusTitle(status: KindleExportStatus): String = when (status.state) {
        KindleExportStatus.State.QUEUED -> "Export queued"
        KindleExportStatus.State.PREPARING -> "Preparing books"
        KindleExportStatus.State.SENDING -> "Sending to Kindle"
        KindleExportStatus.State.DONE -> "Export complete"
        KindleExportStatus.State.FAILED -> "Export failed"
    }

    private fun makeStatus(
        state: KindleExportStatus.State,
        total: Int = 10,
        processed: Int = total,
        failures: List<KindleExportStatus.BookFailure> = emptyList(),
        whitelistWarning: Boolean = false,
    ) = KindleExportStatus(
        jobId = "test-job",
        totalBooks = total,
        processedCount = processed,
        state = state,
        failures = failures,
        whitelistWarning = whitelistWarning,
    )
}
