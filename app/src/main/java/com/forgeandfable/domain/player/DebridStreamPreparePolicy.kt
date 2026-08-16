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
}
