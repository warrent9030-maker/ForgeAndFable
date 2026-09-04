package com.forgeandfable.domain.download

import kotlin.math.roundToLong

data class DownloadProgressState(
    val itemId: Long,
    val title: String,
    val progress: Float = 0f,
    val bytesRead: Long = -1L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val detail: String? = null,
    val isCancelled: Boolean = false,
    val isPaused: Boolean = false,
) {
    val hasKnownSize: Boolean = totalBytes > 0L && bytesRead >= 0L

    /**
     * Rolling download speed over a trailing *time* window.
     *
     * The download loop reports progress on every 8 KB buffer read — hundreds of
     * callbacks per second — so a fixed count of samples measured only a few
     * milliseconds of socket activity and reported whatever burst happened to
     * land in it, rather than the sustained transfer rate. Sampling is bounded by
     * time instead, and no speed is reported until enough time has elapsed to
     * make one meaningful.
     *
     * [bytesRead] is cumulative, so ignoring callbacks that arrive inside
     * [minSampleIntervalMs] loses no information — the next accepted sample
     * carries the bytes anyway.
     */
    class SpeedTracker(
        private val windowMs: Long = 5_000L,
        private val minSampleIntervalMs: Long = 250L,
        private val minSpanMs: Long = 1_000L,
    ) {
        private val samples = ArrayDeque<Sample>()

        fun addSample(bytesRead: Long, timestampMs: Long = System.currentTimeMillis()): Long {
            if (bytesRead < 0L) return speedBytesPerSec()
            val last = samples.lastOrNull()
            if (last != null && timestampMs - last.timestampMs < minSampleIntervalMs) {
                return speedBytesPerSec()
            }
            samples += Sample(bytesRead, timestampMs)
            while (samples.size > 2 && timestampMs - samples.first().timestampMs > windowMs) {
                samples.removeFirst()
            }
            return speedBytesPerSec()
        }

        /**
         * Drops accumulated samples. Call when progress jumps discontinuously —
         * resuming a multi-part download credits an already-finished part
         * instantly, and folding that into the window reports an absurd speed
         * and a near-zero ETA.
         */
        fun reset() {
            samples.clear()
        }

        fun speedBytesPerSec(): Long {
            val first = samples.firstOrNull() ?: return 0L
            val last = samples.lastOrNull() ?: return 0L
            val deltaBytes = last.bytesRead - first.bytesRead
            val deltaMs = last.timestampMs - first.timestampMs
            // Below minSpanMs there is not enough elapsed time for a stable rate;
            // report nothing so the UI says "Calculating..." instead of a wild number.
            if (deltaBytes <= 0L || deltaMs < minSpanMs) return 0L
            return (deltaBytes * 1000.0 / deltaMs).roundToLong()
        }

        fun etaSeconds(totalBytes: Long, bytesRead: Long): Long {
            val speed = speedBytesPerSec()
            if (totalBytes <= 0L || bytesRead < 0L || speed <= 0L) return -1L
            return ((totalBytes - bytesRead).coerceAtLeast(0L) / speed.toDouble()).roundToLong()
        }

        private data class Sample(
            val bytesRead: Long,
            val timestampMs: Long,
        )
    }
}
