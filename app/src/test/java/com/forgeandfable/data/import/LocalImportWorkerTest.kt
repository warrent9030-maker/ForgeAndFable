package com.forgeandfable.data.localimport

import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.workDataOf
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LocalImportWorkerTest {
    @Test
    fun inputDataRemovesDuplicateUrisWithoutChangingFirstSeenOrder() {
        val data = LocalImportWorker.inputData(listOf("content://books/b", "content://books/a", "content://books/b"))

        assertArrayEquals(
            arrayOf("content://books/b", "content://books/a"),
            data.getStringArray(LocalImportWorker.KEY_URIS),
        )
    }

    @Test
    fun uniqueWorkNameIsOrderIndependentAndChangesForDifferentRequests() {
        val first = LocalImportScheduler.uniqueWorkName(listOf("content://books/a", "content://books/b"))
        val reordered = LocalImportScheduler.uniqueWorkName(listOf("content://books/b", "content://books/a"))
        val different = LocalImportScheduler.uniqueWorkName(listOf("content://books/c"))

        assertEquals(first, reordered)
        assertNotEquals(first, different)
    }

    @Test
    fun terminalFailureWithoutWorkerOutputHasDurableFallbackSummary() {
        val info = WorkInfo(
            UUID.randomUUID(),
            WorkInfo.State.FAILED,
            setOf(LocalImportWorker.TAG),
            Data.EMPTY,
            workDataOf(LocalImportWorker.KEY_PROGRESS to 0.4f),
        )

        assertEquals(
            LocalImportSummary(0, 0, listOf("Import failed")),
            LocalImportWorker.summary(info),
        )
        assertEquals(1f, LocalImportWorker.progress(info))
    }
}
