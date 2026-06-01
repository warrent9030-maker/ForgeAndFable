package com.forgeandfable.domain.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.forgeandfable.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Foreground service that hosts the ExoPlayer via Media3 MediaSession.
 *
 * Required manifest entry:
 * ```xml
 * <service
 *     android:name=".domain.player.PlaybackService"
 *     android:exported="false"
 *     android:foregroundServiceType="mediaPlayback">
 *     <intent-filter>
 *         <action android:name="androidx.media3.session.MediaSessionService"/>
 *     </intent-filter>
 * </service>
 * ```
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    private lateinit var mediaSession: MediaSession
    @Inject lateinit var playerManager: ForgePlayerManager

    override fun onCreate() {
        super.onCreate()

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, playerManager.exoPlayer)
            .setSessionActivity(pendingIntent)
            .setId("forge_and_fable_playback")
            .build()

        addSession(mediaSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession.player
        if (player.playWhenReady) {
            // Keep playing in background — don't stop
        } else {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession.release()
        super.onDestroy()
    }
}
