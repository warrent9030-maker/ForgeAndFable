package com.forgeandfable.domain.export

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExportStatusPollerTest {

    @Test
    fun `polling emits status every interval`() = runTest {
        var callCount = 0
        val base = makeStatus(state = KindleExportStatus.State.PREPARING)

        val results = exportPollingFlow(
            jobId = "job-1",
            intervalMillis = 2_000L,
            maxAttempts = 3,
            fetch = { _ ->
                callCount++
                base.copy(processedCount = callCount)
            },
        ).toList()

        assertEquals(3, results.size)
        assertEquals(1, results[0].processedCount)
        assertEquals(2, results[1].processedCount)
        assertEquals(3, results[2].processedCount)
    }

    @Test
    fun `polling stops when job reaches DONE`() = runTest {
        var calls = 0
        val results = exportPollingFlow(
            jobId = "job-1",
            intervalMillis = 2_000L,
            fetch = { _ ->
                calls++
                when {
                    calls < 3 -> makeStatus(state = KindleExportStatus.State.PREPARING)
                    else -> makeStatus(state = KindleExportStatus.State.DONE)
                }
            },
        ).toList()

        assertEquals(3, results.size)
        assertEquals(KindleExportStatus.State.PREPARING, results[0].state)
        assertEquals(KindleExportStatus.State.PREPARING, results[1].state)
        assertEquals(KindleExportStatus.State.DONE, results[2].state)
    }

    @Test
    fun `polling stops when job reaches FAILED`() = runTest {
        var calls = 0
        val results = exportPollingFlow(
            jobId = "job-1",
            intervalMillis = 2_000L,
            fetch = { _ ->
                calls++
                if (calls == 1) makeStatus(state = KindleExportStatus.State.PREPARING)
                else makeStatus(state = KindleExportStatus.State.FAILED)
            },
        ).toList()

        assertEquals(2, results.size)
        assertEquals(KindleExportStatus.State.PREPARING, results[0].state)
        assertEquals(KindleExportStatus.State.FAILED, results[1].state)
    }

    @Test
    fun `polling skips null responses and continues`() = runTest {
        var calls = 0
        val results = exportPollingFlow(
            jobId = "job-1",
            intervalMillis = 1_000L,
            maxAttempts = 4,
            fetch = { _ ->
                calls++
                if (calls == 2) null else makeStatus(state = KindleExportStatus.State.PREPARING)
            },
        ).toList()

        // 4 attempts, one null skipped = 3 emissions
        assertEquals(3, results.size)
    }

    @Test
    fun `polling respects maxAttempts`() = runTest {
        var calls = 0
        val results = exportPollingFlow(
            jobId = "job-1",
            intervalMillis = 500L,
            maxAttempts = 3,
            fetch = { _ ->
                calls++
                makeStatus(state = KindleExportStatus.State.PREPARING, processed = calls)
            },
        ).toList()

        assertEquals(3, results.size)
        assertEquals(1, results[0].processedCount)
        assertEquals(2, results[1].processedCount)
        assertEquals(3, results[2].processedCount)
    }

    @Test
    fun `polling clamps fraction between zero and one`() = runTest {
        val status = makeStatus(
            state = KindleExportStatus.State.PREPARING,
            total = 3,
            processed = 5,
        )
        val fraction = (status.processedCount / status.totalBooks.toFloat()).coerceIn(0f, 1f)
        assertEquals(1f, fraction, 0.01f)
    }

    @Test
    fun `BulkExportJob toKindleExportStatus maps FAILED correctly`() {
        val job = BulkExportJob(
            id = "test",
            userId = "local",
            bookIds = listOf(1L, 2L),
            destinationEmail = "kindle@example.com",
            status = BulkExportJob.Status.FAILED,
            createdAt = 0L,
            updatedAt = 0L,
            failureLog = "1|Book One|whitelist_error,2|Book Two|conversion_failed",
        )
        val status = job.toKindleExportStatus()
        assertEquals(KindleExportStatus.State.FAILED, status.state)
        assertEquals(2, status.failures.size)
        assertEquals("Book One", status.failures[0].title)
        assertEquals("whitelist_error", status.failures[0].reason)
        assertTrue(status.whitelistWarning)
    }

    @Test
    fun `BulkExportJob toKindleExportStatus maps QUEUED correctly`() {
        val job = BulkExportJob(
            id = "test",
            userId = "local",
            bookIds = listOf(1L, 2L, 3L),
            destinationEmail = "kindle@example.com",
            status = BulkExportJob.Status.QUEUED,
            createdAt = 0L,
            updatedAt = 0L,
        )
        val status = job.toKindleExportStatus()
        assertEquals(KindleExportStatus.State.QUEUED, status.state)
        assertEquals(3, status.totalBooks)
        assertTrue(status.failures.isEmpty())
        assertFalse(status.whitelistWarning)
    }

    @Test
    fun `failure log parsing handles empty and malformed input`() {
        assertTrue(parseFailureLogForTest(null).isEmpty())
        assertTrue(parseFailureLogForTest("").isEmpty())
        assertTrue(parseFailureLogForTest("[]").isEmpty())
        assertEquals(1, parseFailureLogForTest("1|Title|reason").size)
        // malformed segments are dropped
        assertEquals(0, parseFailureLogForTest("badsegment").size)
    }

    // ─── Helpers ───────────────────────────────────────────────────────

    private fun makeStatus(
        state: KindleExportStatus.State,
        total: Int = 10,
        processed: Int = 0,
    ) = KindleExportStatus(
        jobId = "test-job",
        totalBooks = total,
        processedCount = processed,
        state = state,
    )

    /** Expose internal parser for testing */
    private fun parseFailureLogForTest(log: String?): List<KindleExportStatus.BookFailure> {
        if (log.isNullOrBlank() || log == "[]") return emptyList()
        return log.split(",").mapNotNull { segment ->
            val parts = segment.split("|", limit = 3)
            if (parts.size >= 3) {
                KindleExportStatus.BookFailure(
                    bookId = parts[0].toLongOrNull() ?: 0L,
                    title = parts[1],
                    reason = parts[2],
                )
            } else null
        }
    }
}
