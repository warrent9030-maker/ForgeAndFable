package com.forgeandfable.domain.player

import android.content.Intent
import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WAR-56: a background media-button Play must put the service in the foreground before it plays. */
class MediaButtonForegroundTest {
    @Test
    fun `play and play-pause from a paused session go foreground first`() {
        assertTrue(hold(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertTrue(hold(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
    }

    @Test
    fun `nothing extra while already playing or already holding`() {
        assertFalse(hold(KeyEvent.KEYCODE_MEDIA_PLAY, playWhenReady = true))
        assertFalse(hold(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, alreadyHolding = true))
    }

    @Test
    fun `other keys and other starts are left to Media3`() {
        // MediaButtonReceiver never starts the service for these.
        assertFalse(hold(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertFalse(hold(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertFalse(hold(null))
        // The app's own start (ForgePlayerManager.ensurePlaybackService) plays in the foreground already.
        assertFalse(
            MediaButtonForeground.shouldHold(
                action = "androidx.media3.session.MediaSessionService",
                keyCode = null,
                playWhenReady = false,
                alreadyHolding = false,
            ),
        )
    }

    @Test
    fun `the hold outlasts playback resumption's own timeout`() {
        assertTrue(MediaButtonForeground.RELEASE_AFTER_MS > 10_000L)
    }

    private fun hold(keyCode: Int?, playWhenReady: Boolean = false, alreadyHolding: Boolean = false) =
        MediaButtonForeground.shouldHold(Intent.ACTION_MEDIA_BUTTON, keyCode, playWhenReady, alreadyHolding)
}
