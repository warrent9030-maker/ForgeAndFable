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
