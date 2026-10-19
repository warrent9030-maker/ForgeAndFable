package com.forgeandfable.domain.download

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSummaryStateTest {
    @Test fun lateProgressCannotReviveRetiredTransferUntilExplicitStart() {
        val delivered = mutableListOf<List<DownloadProgressState>>()
        val state = DownloadSummaryState(nowMillis = { 0 }, deliver = delivered::add)
        state.update(item(1))
        state.remove(1)
        state.update(item(1).copy(progress = 0.9f))
        assertTrue(delivered.last().isEmpty())
        assertEquals(2, delivered.size)
        state.update(item(1), force = true)
        assertEquals(1L, delivered.last().single().itemId)
    }

    @Test fun chunksShareOneThrottleAndLatestValuesAreDelivered() {
        var now = 0L
        val delivered = mutableListOf<List<DownloadProgressState>>()
        val state = DownloadSummaryState(nowMillis = { now }, deliver = delivered::add)
        state.update(item(1))
        repeat(1000) { state.update(item(1).copy(progress = it / 1000f)) }
        assertEquals(1, delivered.size)
        now = 1_000
        state.update(item(1).copy(progress = 0.75f))
        assertEquals(2, delivered.size)
        assertEquals(0.75f, delivered.last().single().progress)
    }

    @Test fun startAndEveryRemovalBypassThrottleWithoutLosingOtherWorkers() {
        val delivered = mutableListOf<List<DownloadProgressState>>()
        val state = DownloadSummaryState(nowMillis = { 0 }, deliver = delivered::add)
        state.update(item(1))
        state.update(item(2))
        assertEquals(listOf(1L, 2L), delivered.last().map { it.itemId })
        state.remove(1) // completion, failure, pause and cancellation all retire a row
        assertEquals(listOf(2L), delivered.last().map { it.itemId })
        state.remove(2)
        assertTrue(delivered.last().isEmpty())
        state.update(item(3))
        assertEquals(5, delivered.size)
    }

    @Test fun forcedTransitionAndMonotonicIntervals() {
        var now = 5_000L
        var posts = 0
        val state = DownloadSummaryState(nowMillis = { now }) { posts++ }
        state.update(item(1))
        state.update(item(1), force = true)
        now += 999
        state.update(item(1))
        assertEquals(2, posts)
        now++
        state.update(item(1))
        assertEquals(3, posts)
    }

    @Test fun concurrentChunkProducersCannotPassThrottleTogether() {
        var posts = 0
        val state = DownloadSummaryState(nowMillis = { 0 }) { posts++ }
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(4)
        try {
            val work = (1..4).map {
                pool.submit {
                    start.await()
                    repeat(250) { state.update(item(1)) }
                }
            }
            start.countDown()
            work.forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals(1, posts)
        } finally {
            pool.shutdownNow()
        }
    }

    private fun item(id: Long) = DownloadProgressState(itemId = id, title = "Fixture $id")
}
