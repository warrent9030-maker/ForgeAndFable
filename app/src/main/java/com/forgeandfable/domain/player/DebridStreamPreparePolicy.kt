package com.forgeandfable.domain.player

import com.forgeandfable.domain.model.DownloadStatus

/**
 * Download-status rules for magnet → debrid stream preparation.
 *
 * Stream preparation adds the torrent to TorBox/Real-Debrid and stores file
 * IDs so playback can use provider URLs. It must **not** mark the library item
 * as pending a local device download (`QUEUED` / `WAITING` / `READY` /
 * `DOWNLOADING`), or WorkManager / detail auto-resume will start downloading
 * an audiobook the user only meant to stream.
 */
object DebridStreamPreparePolicy {
    /** Status written while/after preparing a debrid torrent for streaming only. */
    val persistedDownloadStatus: DownloadStatus = DownloadStatus.NONE

    /**
     * `READY` means "debrid files available — download to device when possible."
     * If the user starts Stream while still in that state (e.g. after an earlier
     * stream prepare incorrectly left READY), clear it so auto-resume and the
     * download worker do not treat streaming as a download request.
     */
    fun shouldClearReadyForStream(
        downloadStatus: DownloadStatus,
        localFilePath: String?,
    ): Boolean =
        downloadStatus == DownloadStatus.READY && localFilePath.isNullOrBlank()

    /**
     * Persist the library row only once debrid files are Ready. Writing earlier
     * leaves a torrent-backed row if stream prepare is cancelled mid-poll.
     */
    fun shouldPersistPreparedStream(filesReady: Boolean): Boolean = filesReady

    /**
     * How long an in-flight preparation stays valid before it is treated as
     * abandoned.
     *
     * Generous, because the wait it covers is a provider downloading a whole
     * torrent from a possibly ill-seeded swarm. The point is only to stop a
     * preparation that silently died from lingering on the row forever.
     */
    const val PREPARATION_EXPIRY_MS: Long = 6L * 60L * 60L * 1000L

    /**
     * True when the row carries a stream preparation that is still worth
     * rejoining, rather than one to be cleared and started fresh.
     */
    fun hasLivePreparation(
        streamPrepareTorrentId: String?,
        streamPrepareStartedAt: Long?,
        now: Long,
    ): Boolean {
        if (streamPrepareTorrentId.isNullOrBlank()) return false
        val startedAt = streamPrepareStartedAt ?: return false
        val age = now - startedAt
        // A start time in the future means the clock moved; rejoin rather than
        // discard, since the torrent id is still the provider's own handle.
        return age < PREPARATION_EXPIRY_MS
    }
}
