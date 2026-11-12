package com.forgeandfable.data.download

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridDownloadLocksTest {

    @After
    fun tearDown() {
        DebridDownloadLocks.clear()
    }

    @Test
    fun secondAcquireOnTheSameItemMissesUntilRelease() {
        assertTrue(DebridDownloadLocks.tryAcquire(9L))
        assertFalse(DebridDownloadLocks.tryAcquire(9L))
        assertTrue(DebridDownloadLocks.isLocked(9L))
        DebridDownloadLocks.release(9L)
        assertFalse(DebridDownloadLocks.isLocked(9L))
        assertTrue(DebridDownloadLocks.tryAcquire(9L))
    }

    @Test
    fun unsavedItemsDoNotTakeALock() {
        assertTrue(DebridDownloadLocks.tryAcquire(0L))
        assertTrue(DebridDownloadLocks.tryAcquire(0L))
        assertFalse(DebridDownloadLocks.isLocked(0L))
    }

    @Test
    fun releasingAnUnsavedItemIsANoOp() {
        DebridDownloadLocks.release(0L)
        DebridDownloadLocks.release(-3L)
        assertEquals(emptySet<Long>(), DebridDownloadLocks.held.value)
    }

    @Test
    fun heldPublishesAcquireAndRelease() {
        // WAR-53: the detail page re-checks "Remove download" from this flow.
        assertEquals(emptySet<Long>(), DebridDownloadLocks.held.value)
        DebridDownloadLocks.tryAcquire(4L)
        DebridDownloadLocks.tryAcquire(5L)
        assertEquals(setOf(4L, 5L), DebridDownloadLocks.held.value)
        DebridDownloadLocks.release(4L)
        assertEquals(setOf(5L), DebridDownloadLocks.held.value)
    }

    @Test
    fun concurrentAcquiresGrantTheLockOnce() {
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        val wins = java.util.concurrent.atomic.AtomicInteger()
        val tasks = (1..64).map { java.util.concurrent.Callable { if (DebridDownloadLocks.tryAcquire(77L)) wins.incrementAndGet() } }
        pool.invokeAll(tasks)
        pool.shutdown()
        assertEquals(1, wins.get())
    }
}
