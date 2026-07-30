package com.forgeandfable.domain.player

fun AudiobookStreamResult.toUserMessage(): String = when (this) {
    is AudiobookStreamResult.ProviderUnavailable ->
        "$provider is unavailable. Check its settings and try again."
    is AudiobookStreamResult.ResolutionFailed -> userMessage
    AudiobookStreamResult.NoPlayableAudio ->
        "No playable audiobook audio was found for this source."
    AudiobookStreamResult.UnsupportedSource ->
        "This source cannot be streamed."
    is AudiobookStreamResult.Playable ->
        "Unable to start audiobook playback."
}

/** Shown when Play/Stream is attempted on a magnet/torrent source that still needs debrid. */
const val TORRENT_SOURCE_NEEDS_DOWNLOAD =
    "This source is a torrent. Use Add & Download with TorBox or Real-Debrid, then play."

