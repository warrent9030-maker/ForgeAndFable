package com.forgeandfable.domain.player

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException

/** Allows one retry only for an expired/unauthorized HTTP stream. */
object StreamPlaybackErrorPolicy {
    @OptIn(markerClass = [UnstableApi::class])
    fun shouldRefresh(error: PlaybackException, hasDescriptor: Boolean, alreadyRetried: Boolean): Boolean {
        if (!hasDescriptor || alreadyRetried || error.errorCode != PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) return false
        val sourceError = (error as? ExoPlaybackException)?.getSourceException() ?: error.cause
        return (sourceError as? HttpDataSource.InvalidResponseCodeException)?.responseCode in setOf(401, 403, 404)
    }
}
