package com.forgeandfable.domain.readaloud

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Read-aloud as a Media3 [Player], so the media session can drive it from the
 * notification, lock screen, headset buttons and car controls. It holds no
 * state of its own: it mirrors [ReadAloudController.state] and forwards
 * commands back. Next and previous move by sentence.
 */
@OptIn(UnstableApi::class)
internal class ReadAloudPlayer(
    looper: Looper,
    private val controller: ReadAloudController,
) : SimpleBasePlayer(looper) {

    /** Re-reads the controller's state; call on the main thread after it changes. */
    fun refresh() = invalidateState()

    override fun getState(): State {
        val state = controller.state.value
        val itemId = state.itemId
        val builder = State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlayWhenReady(state.isPlaying, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackParameters(PlaybackParameters(state.speechRate))
        if (itemId == null) {
            return builder.setPlaybackState(Player.STATE_IDLE).build()
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(state.bookTitle)
            .setArtist(state.chapterTitle.ifBlank { "Read aloud" })
            .setDisplayTitle(state.bookTitle)
            .setSubtitle(state.chapterTitle)
            .build()
        val item = MediaItemData.Builder("read-aloud-$itemId")
            .setMediaItem(
                MediaItem.Builder()
                    .setMediaId("read-aloud-$itemId")
                    .setMediaMetadata(metadata)
                    .build(),
            )
            .setMediaMetadata(metadata)
            .setDurationUs(C.TIME_UNSET)
            // Speech has no fixed length, so it is presented as a live item:
            // with a single item, Media3 only forwards "next" (headset,
            // notification) for a live, dynamic one, and "previous" for a
            // seekable one. Scrubbing stays off; that command is not offered.
            .setLiveConfiguration(MediaItem.LiveConfiguration.UNSET)
            .setIsDynamic(true)
            .setIsSeekable(true)
            .build()
        return builder
            .setPlaylist(listOf(item))
            .setPlaybackState(Player.STATE_READY)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) controller.resume() else controller.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        controller.stop()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> controller.nextSentence()
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> controller.previousSentence()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        controller.setSpeechRate(playbackParameters.speed)
        return Futures.immediateVoidFuture()
    }

    private companion object {
        val COMMANDS: Player.Commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_GET_TIMELINE,
            )
            .build()
    }
}
