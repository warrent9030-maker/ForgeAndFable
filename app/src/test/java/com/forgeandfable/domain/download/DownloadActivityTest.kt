package com.forgeandfable.domain.download

import org.junit.Assert.*
import org.junit.Test

class DownloadActivityTest {
    @Test fun `unknown size reports actual bytes without ETA or percentage`() {
        val text = DownloadActivity(2048, null, 1024, 1000).label(1000)
        assertTrue(text.contains("2.0 KB received"))
        assertTrue(text.contains("1.0 KB/s"))
        assertFalse(text.contains("left"))
        assertFalse(text.contains("%"))
    }
    @Test fun `stalled progress ages out speed and ETA`() {
        val sample = DownloadActivity(2048, 4096, 1024, 1000)
        assertTrue(sample.label(1000).contains("left"))
        assertFalse(sample.label(6000).contains("/s"))
        assertTrue(sample.label(11000).contains("Waiting for data"))
        assertFalse(sample.label(11000).contains("left"))
    }
    @Test fun `finalization and part restarts are explicit`() {
        assertEquals("Part 2 of 3 · Finishing download…", DownloadActivity(10, 10, 0, 0, 2, 3, finalizing = true).label(0))
        assertTrue(DownloadActivity(0, null, 0, 0, restarting = true).label(0).contains("restarting this file"))
    }
}
