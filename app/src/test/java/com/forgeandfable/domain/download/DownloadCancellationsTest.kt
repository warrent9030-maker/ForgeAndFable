package com.forgeandfable.domain.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadCancellationsTest {
    @Test
    fun clearingCancellationAllowsTheSameItemToRetry() {
        val itemId = 42L
        DownloadCancellations.clear(itemId)

        DownloadCancellations.cancel(itemId)
        assertTrue(DownloadCancellations.isCancelled(itemId))

        DownloadCancellations.clear(itemId)
        assertFalse(DownloadCancellations.isCancelled(itemId))
    }
}
