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

/** Shown when Play needs a debrid provider but none is configured/available. */
const val TORRENT_SOURCE_NEEDS_DOWNLOAD =
    "Enable TorBox or Real-Debrid in Settings, then try Stream again."

/** Shown when debrid accepted the magnet but files are not ready yet. */
const val DEBRID_STREAM_STILL_PREPARING =
    "Debrid is still preparing this torrent. Tap Stream again in a moment."

