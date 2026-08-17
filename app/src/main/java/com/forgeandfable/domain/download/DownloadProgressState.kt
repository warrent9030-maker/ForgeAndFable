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
    val isCancelled: Boolean = false,
    val isPaused: Boolean = false,
) {
    val hasKnownSize: Boolean = totalBytes > 0L && bytesRead >= 0L

    class SpeedTracker(
        private val maxSamples: Int = 10,
    ) {
        private val samples = ArrayDeque<Sample>()

        fun addSample(bytesRead: Long, timestampMs: Long = System.currentTimeMillis()): Long {
            if (bytesRead < 0L) return 0L
            samples += Sample(bytesRead, timestampMs)
            while (samples.size > maxSamples) samples.removeFirst()
            return speedBytesPerSec()
        }

        fun speedBytesPerSec(): Long {
            val first = samples.firstOrNull() ?: return 0L
            val last = samples.lastOrNull() ?: return 0L
            val deltaBytes = last.bytesRead - first.bytesRead
            val deltaMs = last.timestampMs - first.timestampMs
            if (deltaBytes <= 0L || deltaMs <= 0L) return 0L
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
