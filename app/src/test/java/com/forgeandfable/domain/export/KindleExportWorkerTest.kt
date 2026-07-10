package com.forgeandfable.domain.export

import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.workDataOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.UUID

class KindleExportWorkerTest {
    @Test
    fun parseStatusUsesTerminalOutputDataInsteadOfStaleProgress() {
        val failure = KindleExportStatus.BookFailure(9L, "Title, with punctuation", "Failed | safely")
        val output = workDataOf(
            "progress_total" to 2,
            "progress_processed" to 2,
            "progress_failures" to KindleFailureLogCodec.encode(listOf(failure)),
            "progress_state" to KindleExportStatus.State.FAILED.name,
        )
        val staleProgress = workDataOf(
            "progress_total" to 2,
            "progress_processed" to 1,
            "progress_failures" to "[]",
            "progress_state" to KindleExportStatus.State.PREPARING.name,
        )
        val info = WorkInfo(
            UUID.randomUUID(),
            WorkInfo.State.FAILED,
            emptySet(),
            output,
            staleProgress,
        )

        val status = KindleExportWorker.parseStatus(info)

        assertNotNull(status)
        assertEquals(KindleExportStatus.State.FAILED, status?.state)
        assertEquals(2, status?.processedCount)
        assertEquals(listOf(failure), status?.failures)
    }

    @Test
    fun parseStatusReturnsNullBeforeWorkerReportsProgress() {
        val info = WorkInfo(
            UUID.randomUUID(),
            WorkInfo.State.ENQUEUED,
            emptySet(),
            Data.EMPTY,
            Data.EMPTY,
        )

        assertEquals(null, KindleExportWorker.parseStatus(info))
    }
}
