package com.forgeandfable.domain.download

import com.forgeandfable.domain.model.DownloadStatus

/**
 * The single rule for whether a stored download fraction may be shown.
 *
 * Home and Book detail both render transfer progress, and a percentage that
 * means different things on two screens is worse than none — so the decision
 * lives here rather than in either UI layer.
 *
 * A percentage is only honest while bytes are actually moving, or while a
 * paused transfer still holds the last fraction the worker persisted.
 * QUEUED, WAITING and READY items are blocked on the provider, so a 0% bar
 * would read as a stalled download rather than a queued one; those report
 * null and let the caller show a status label instead.
 */
object DownloadProgressDisplay {

    /** Clamped 0f..1f fraction, or null when no percentage should be shown. */
    fun fractionOrNull(status: DownloadStatus, rawProgress: Float): Float? {
        if (status != DownloadStatus.DOWNLOADING && status != DownloadStatus.PAUSED) return null
        if (rawProgress.isNaN() || rawProgress <= 0f) return null
        return rawProgress.coerceIn(0f, 1f)
    }

    /**
     * Whole percent, or null when no percentage should be shown. Truncates, so
     * a partial transfer never reads as a misleading 100%.
     */
    fun percentOrNull(status: DownloadStatus, rawProgress: Float): Int? =
        fractionOrNull(status, rawProgress)?.let { (it * 100).toInt() }
}
