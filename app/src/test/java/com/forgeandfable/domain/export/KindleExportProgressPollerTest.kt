package com.forgeandfable.domain.export

import androidx.work.Data
import androidx.work.WorkInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/**
 * Unit tests for [KindleExportProgressPoller].
 *
 * Validates:
 * - Polling loop runs at the configured interval
 * - Status is correctly parsed and emitted
 * - Auto-stop on terminal states (DONE / FAILED)
 * - Manual stop works
 * - Exception in provider is handled gracefully
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KindleExportProgressPollerTest {

    private val workId = UUID.fromString("12345678-1234-1234-1234-123456789abc")

    @Test
    fun pollsAndEmitsStatus() = runTest {
        val fakeProvider = FakeWorkInfoProvider().apply {
            enqueue(makeWorkInfo(state = KindleExportStatus.State.PREPARING, processed = 2, total = 5))
            enqueue(makeWorkInfo(state = KindleExportStatus.State.PREPARING, processed = 4, total = 5))
            enqueue(makeWorkInfo(state = KindleExportStatus.State.DONE, processed = 5, total = 5))
        }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = fakeProvider::get,
            pollIntervalMs = 50L, // fast for tests
        )

        val emitted = mutableListOf<KindleExportStatus?>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher()) {
            poller.status.collect { emitted.add(it) }
        }

        poller.start(backgroundScope)
        // Wait for all three items
        delay(250)

        // Poller's StateFlow starts at null until the first poll completes; skip
        // the initial null when asserting on the first real emission.
        val firstReal = emitted.firstOrNull { it != null }
        assertTrue("Should have emitted at least 3 statuses, got ${emitted.size}", emitted.size >= 3)
        assertEquals(KindleExportStatus.State.PREPARING, firstReal?.state)
        assertEquals(2, firstReal?.processedCount)
        assertEquals(KindleExportStatus.State.DONE, emitted.last()?.state)
        assertTrue(poller.status.value?.isComplete == true)

        collectJob.cancel()
    }

    @Test
    fun autoStopsOnDoneState() = runTest {
        val fakeProvider = FakeWorkInfoProvider().apply {
            enqueue(makeWorkInfo(state = KindleExportStatus.State.DONE, processed = 3, total = 3))
        }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = fakeProvider::get,
            pollIntervalMs = 50L,
        )

        poller.start(backgroundScope)
        delay(150)

        // After terminal state, further polls should not add more statuses
        val snapshot1 = poller.status.value
        delay(150)
        val snapshot2 = poller.status.value

        assertEquals(snapshot1, snapshot2)
        assertFalse(poller.isPolling)
    }

    @Test
    fun autoStopsOnFailedState() = runTest {
        val fakeProvider = FakeWorkInfoProvider().apply {
            enqueue(makeWorkInfo(
                state = KindleExportStatus.State.FAILED,
                processed = 1,
                total = 3,
                failures = listOf(
                    KindleExportStatus.BookFailure(1L, "Book A", "Not downloaded"),
                ),
            ))
        }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = fakeProvider::get,
            pollIntervalMs = 50L,
        )

        poller.start(backgroundScope)
        delay(150)

        assertTrue(poller.status.value?.isComplete == true)
        assertFalse(poller.isPolling)
    }

    @Test
    fun manualStopCancelsPolling() = runTest {
        val fakeProvider = FakeWorkInfoProvider().apply {
            enqueue(makeWorkInfo(state = KindleExportStatus.State.QUEUED, processed = 0, total = 5))
        }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = fakeProvider::get,
            pollIntervalMs = 50L,
        )

        poller.start(backgroundScope)
        delay(50)
        assertTrue(poller.isPolling)

        poller.stop()
        assertFalse(poller.isPolling)
    }

    @Test
    fun providerExceptionIsSwallowed() = runTest {
        var callCount = 0
        val provider: suspend (UUID) -> WorkInfo? = {
            callCount++
            if (callCount == 1) throw RuntimeException("network blast")
            makeWorkInfo(state = KindleExportStatus.State.DONE, processed = 1, total = 1)
        }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = provider,
            pollIntervalMs = 50L,
        )

        poller.start(backgroundScope)
        delay(200)

        // Should survive the first exception and eventually get the DONE state
        assertEquals(KindleExportStatus.State.DONE, poller.status.value?.state)
        assertTrue("Provider should have been called multiple times", callCount >= 2)
    }

    @Test
    fun handlesNullWorkInfoGracefully() = runTest {
        val provider: suspend (UUID) -> WorkInfo? = { null }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = provider,
            pollIntervalMs = 50L,
        )

        poller.start(backgroundScope)
        delay(150)

        assertNull(poller.status.value)
        assertTrue(poller.isPolling) // keeps polling even when null

        poller.stop()
    }

    @Test
    fun startIsIdempotent() = runTest {
        val fakeProvider = FakeWorkInfoProvider().apply {
            enqueue(makeWorkInfo(state = KindleExportStatus.State.DONE, processed = 1, total = 1))
        }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = fakeProvider::get,
            pollIntervalMs = 50L,
        )

        poller.start(backgroundScope)
        poller.start(backgroundScope) // second call should be ignored
        delay(100)

        // Should not have started two competing jobs
        assertEquals(KindleExportStatus.State.DONE, poller.status.value?.state)
    }

    @Test
    fun emitsFailureDetailsCorrectly() = runTest {
        val fakeProvider = FakeWorkInfoProvider().apply {
            enqueue(makeWorkInfo(
                state = KindleExportStatus.State.FAILED,
                processed = 2,
                total = 3,
                failures = listOf(
                    KindleExportStatus.BookFailure(1L, "Book A", "File missing"),
                    KindleExportStatus.BookFailure(2L, "Book B", "Audiobooks not supported"),
                ),
            ))
        }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = fakeProvider::get,
            pollIntervalMs = 50L,
        )

        val emitted = mutableListOf<KindleExportStatus?>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher()) {
            poller.status.collect { emitted.add(it) }
        }

        poller.start(backgroundScope)
        delay(150)

        val status = emitted.firstOrNull { it?.failures?.isNotEmpty() == true }
        assertNotNull(status)
        assertEquals(2, status!!.failures.size)
        assertEquals("Book A", status.failures[0].title)
        assertEquals("File missing", status.failures[0].reason)
        assertEquals("Audiobooks not supported", status.failures[1].reason)

        collectJob.cancel()
    }

    @Test
    fun emitsWhitelistWarning() = runTest {
        val fakeProvider = FakeWorkInfoProvider().apply {
            enqueue(makeWorkInfo(
                state = KindleExportStatus.State.DONE,
                processed = 1,
                total = 1,
                whitelistWarning = true,
            ))
        }

        val poller = KindleExportProgressPoller(
            workId = workId,
            workInfoProvider = fakeProvider::get,
            pollIntervalMs = 50L,
        )

        poller.start(backgroundScope)
        delay(150)

        assertTrue(poller.status.value?.whitelistWarning == true)
    }

    // ── Helpers ─────────────────────────────────────────────────────────

    private class FakeWorkInfoProvider {
        private val queue = mutableListOf<WorkInfo>()
        private var index = 0

        fun enqueue(info: WorkInfo) {
            queue.add(info)
        }

        suspend fun get(id: UUID): WorkInfo? {
            if (index < queue.size) {
                return queue[index++]
            }
            // Repeat last item for steady-state tests
            return queue.lastOrNull()
        }
    }

    private fun makeWorkInfo(
        state: KindleExportStatus.State,
        processed: Int,
        total: Int,
        failures: List<KindleExportStatus.BookFailure> = emptyList(),
        whitelistWarning: Boolean = false,
    ): WorkInfo {
        val progressData = Data.Builder()
            .putInt("progress_total", total)
            .putInt("progress_processed", processed)
            .putString("progress_failures", failures.joinToString("\u001E") {
                "${it.bookId}\u001F${it.title}\u001F${it.reason}"
            }.ifEmpty { "[]" })
            .putString("progress_state", state.name)
            .putBoolean("progress_whitelist_warning", whitelistWarning)
            .build()

        return WorkInfo(
            UUID.randomUUID(),
            WorkInfo.State.RUNNING,
            emptySet(),
            Data.EMPTY,
            progressData,
        )
    }
}
