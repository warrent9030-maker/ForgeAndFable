package com.forgeandfable.data.download

import org.junit.After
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
}
