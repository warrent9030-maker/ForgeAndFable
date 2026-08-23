package com.forgeandfable.domain.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /**
     * The download loop calls back on every 8 KB buffer read. With a fixed
     * 10-sample window that measured about 16 ms of socket activity, so the
     * reported speed was whatever burst landed in it rather than the real rate.
     * A steady 5 MB/s stream must read as 5 MB/s.
     */
    @Test
    fun steadyStreamAtRealCallbackRateReportsTheActualRate() {
        val tracker = DownloadProgressState.SpeedTracker()
        val bytesPerSecond = 5L * 1024 * 1024
        val chunk = 8L * 1024
        val msPerChunk = 1_000.0 * chunk / bytesPerSecond // ~1.5 ms

        var bytes = 0L
        var speed = 0L
        var i = 0
        while (i < 4_000) { // ~6 seconds of transfer
            bytes += chunk
            speed = tracker.addSample(bytesRead = bytes, timestampMs = (i * msPerChunk).toLong())
            i++
        }

        val driftRatio = speed.toDouble() / bytesPerSecond
        assertTrue("expected ~$bytesPerSecond B/s, got $speed", driftRatio in 0.9..1.1)
    }

    @Test
    fun reportsNothingUntilEnoughTimeHasElapsed() {
        val tracker = DownloadProgressState.SpeedTracker()
        tracker.addSample(bytesRead = 0, timestampMs = 0)

        // 300 ms in: a burst must not be extrapolated into a headline figure.
        assertEquals(0L, tracker.addSample(bytesRead = 5_000_000, timestampMs = 300))
        assertEquals(-1L, tracker.etaSeconds(totalBytes = 100_000_000, bytesRead = 5_000_000))
    }

    @Test
    fun oldSamplesFallOutOfTheWindow() {
        val tracker = DownloadProgressState.SpeedTracker()
        // A fast early burst, then a long slow stretch.
        tracker.addSample(bytesRead = 0, timestampMs = 0)
        tracker.addSample(bytesRead = 10_000_000, timestampMs = 1_000)
        var bytes = 10_000_000L
        var speed = 0L
        for (t in 2_000..12_000 step 500) {
            bytes += 500_000 // 1 MB/s
            speed = tracker.addSample(bytesRead = bytes, timestampMs = t.toLong())
        }

        // The 10 MB burst is long outside the window; only the 1 MB/s tail counts.
        val ratio = speed.toDouble() / 1_000_000
        assertTrue("expected ~1 MB/s once the burst aged out, got $speed", ratio in 0.9..1.1)
    }

    @Test
    fun resetDiscardsAnInstantJumpFromAResumedPart() {
        val tracker = DownloadProgressState.SpeedTracker()
        tracker.addSample(bytesRead = 0, timestampMs = 0)
        tracker.addSample(bytesRead = 1_000, timestampMs = 1_000)

        // Resuming credits a finished 200 MB part in no time at all.
        tracker.reset()
        val afterJump = tracker.addSample(bytesRead = 200_000_000, timestampMs = 1_010)

        assertEquals("a credited part is not throughput", 0L, afterJump)
        assertEquals(-1L, tracker.etaSeconds(totalBytes = 400_000_000, bytesRead = 200_000_000))
    }

    @Test
    fun etaUsesTheMeasuredRate() {
        val tracker = DownloadProgressState.SpeedTracker()
        tracker.addSample(bytesRead = 0, timestampMs = 0)
        tracker.addSample(bytesRead = 1_000_000, timestampMs = 1_000) // 1 MB/s

        // 9 MB left at 1 MB/s.
        assertEquals(9L, tracker.etaSeconds(totalBytes = 10_000_000, bytesRead = 1_000_000))
    }

    @Test
    fun stalledTransferReportsNoSpeed() {
        val tracker = DownloadProgressState.SpeedTracker()
        tracker.addSample(bytesRead = 5_000, timestampMs = 0)
        val speed = tracker.addSample(bytesRead = 5_000, timestampMs = 3_000)

        assertEquals(0L, speed)
        assertEquals(-1L, tracker.etaSeconds(totalBytes = 10_000, bytesRead = 5_000))
    }
}
