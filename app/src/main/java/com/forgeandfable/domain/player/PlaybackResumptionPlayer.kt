package com.forgeandfable.domain.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

@UnstableApi
internal object PlaybackResumptionPlayer {
    fun isLoadedAudiobook(sessionPlayer: Player, audiobookPlayer: Player): Boolean {
        var player = sessionPlayer
        while (player is ForwardingPlayer) player = player.wrappedPlayer
        return player === audiobookPlayer && sessionPlayer.mediaItemCount > 0
    }
}
