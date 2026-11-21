package com.forgeandfable.domain.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackResumptionPlayerTest {
    @Test
    fun loadedAudiobookResumesWithOrWithoutSessionWrapper() {
        val audiobook = player(1)
        assertTrue(PlaybackResumptionPlayer.isLoadedAudiobook(audiobook, audiobook))
        assertTrue(PlaybackResumptionPlayer.isLoadedAudiobook(ForwardingPlayer(audiobook), audiobook))
    }

    @Test
    fun emptyAudiobookDoesNotResume() {
        val audiobook = player(0)
        assertFalse(PlaybackResumptionPlayer.isLoadedAudiobook(audiobook, audiobook))
        assertFalse(PlaybackResumptionPlayer.isLoadedAudiobook(ForwardingPlayer(audiobook), audiobook))
    }

    @Test
    fun anotherPlayerDoesNotResumeTheAudiobook() {
        val audiobook = player(1)
        val readAloud = player(1)
        assertFalse(PlaybackResumptionPlayer.isLoadedAudiobook(readAloud, audiobook))
        assertFalse(PlaybackResumptionPlayer.isLoadedAudiobook(ForwardingPlayer(readAloud), audiobook))
    }

    private fun player(itemCount: Int): Player = Proxy.newProxyInstance(
        Player::class.java.classLoader, arrayOf(Player::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getMediaItemCount" -> itemCount
            else -> error("Unexpected player call: ${method.name}")
        }
    } as Player
}
