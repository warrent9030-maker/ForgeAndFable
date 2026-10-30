package com.forgeandfable.domain.player

import android.content.Intent
import android.view.KeyEvent

/**
 * When [PlaybackService] must go foreground itself for a media button.
 *
 * Media3's MediaButtonReceiver starts the service with startForegroundService
 * for Play and Play/Pause (and only those), but Media3 1.3.1 goes foreground
 * only once the player is playing. Started from the background, after a
 * reboot say, that is too late: Android 15+ refuses audio focus to an app
 * that isn't in the foreground yet, so ExoPlayer stays paused, nothing ever
 * goes foreground, and the system kills the app 30 seconds later (WAR-56).
 */
internal object MediaButtonForeground {
    /** How long the service waits for playback before letting its own foreground go. */
    const val RELEASE_AFTER_MS = 15_000L

    fun shouldHold(action: String?, keyCode: Int?, playWhenReady: Boolean, alreadyHolding: Boolean): Boolean =
        action == Intent.ACTION_MEDIA_BUTTON &&
            (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) &&
            !playWhenReady &&
            !alreadyHolding

    /** Once playback started, Media3's own notification owns the foreground; otherwise the hold is released. */
    fun shouldRelease(playbackStarted: Boolean): Boolean = !playbackStarted
}
