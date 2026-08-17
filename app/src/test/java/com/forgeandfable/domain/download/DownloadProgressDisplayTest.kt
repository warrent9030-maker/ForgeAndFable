package com.forgeandfable.domain.download

import com.forgeandfable.domain.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadProgressDisplayTest {
    @Test fun fractionPassesThroughWhileDownloading() {
        assertEquals(0.42f, DownloadProgressDisplay.fractionOrNull(DownloadStatus.DOWNLOADING, 0.42f)!!, 0.0001f)
    }

    @Test fun fractionIsClampedIntoRange() {
        assertEquals(1f, DownloadProgressDisplay.fractionOrNull(DownloadStatus.DOWNLOADING, 3f)!!, 0.0001f)
    }

    @Test fun waitingStatusesYieldNoFraction() {
        // Blocked on the provider, not moving bytes — the caller shows a label.
        listOf(
            DownloadStatus.QUEUED,
            DownloadStatus.WAITING,
            DownloadStatus.READY,
        ).forEach { status ->
            assertNull(DownloadProgressDisplay.fractionOrNull(status, 0.5f))
        }
    }

    @Test fun pausedKeepsTheLastHonestFraction() {
        assertEquals(0.42f, DownloadProgressDisplay.fractionOrNull(DownloadStatus.PAUSED, 0.42f)!!, 0.0001f)
        assertNull(DownloadProgressDisplay.fractionOrNull(DownloadStatus.PAUSED, 0f))
    }

    @Test fun terminalStatusesIgnoreStaleProgress() {
        assertNull(DownloadProgressDisplay.fractionOrNull(DownloadStatus.DOWNLOADED, 1f))
        assertNull(DownloadProgressDisplay.fractionOrNull(DownloadStatus.FAILED, 0.8f))
        assertNull(DownloadProgressDisplay.fractionOrNull(DownloadStatus.NONE, 0.8f))
    }

    @Test fun unusableFractionsAreRejected() {
        assertNull(DownloadProgressDisplay.fractionOrNull(DownloadStatus.DOWNLOADING, 0f))
        assertNull(DownloadProgressDisplay.fractionOrNull(DownloadStatus.DOWNLOADING, -0.5f))
        assertNull(DownloadProgressDisplay.fractionOrNull(DownloadStatus.DOWNLOADING, Float.NaN))
    }

    @Test fun percentTruncatesRatherThanRounding() {
        assertEquals(99, DownloadProgressDisplay.percentOrNull(DownloadStatus.DOWNLOADING, 0.999f))
        assertEquals(64, DownloadProgressDisplay.percentOrNull(DownloadStatus.DOWNLOADING, 0.6499f))
        assertEquals(100, DownloadProgressDisplay.percentOrNull(DownloadStatus.DOWNLOADING, 1f))
    }

    @Test fun percentAgreesWithFractionOnSuppression() {
        DownloadStatus.entries.forEach { status ->
            val fraction = DownloadProgressDisplay.fractionOrNull(status, 0.5f)
            val percent = DownloadProgressDisplay.percentOrNull(status, 0.5f)
            assertEquals(
                "fraction and percent disagree for $status",
                fraction == null,
                percent == null,
            )
        }
    }
}
