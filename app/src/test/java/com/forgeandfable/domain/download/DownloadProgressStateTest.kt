package com.forgeandfable.domain.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadProgressStateTest {
    @Test
    fun speedTrackerComputesSpeedAndEtaFromRecentSamples() {
        val tracker = DownloadProgressState.SpeedTracker()

        tracker.addSample(bytesRead = 0, timestampMs = 0)
        val speed = tracker.addSample(bytesRead = 2_000, timestampMs = 1_000)

        assertEquals(2_000L, speed)
        assertEquals(4L, tracker.etaSeconds(totalBytes = 10_000, bytesRead = 2_000))
    }
}
