package com.forgeandfable.domain.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.forgeandfable.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Foreground service that hosts the ExoPlayer via Media3 MediaLibrarySession.
 *
 * Uses [MediaLibraryService] instead of plain [MediaSessionService] so that
 * Android Auto / Android Automotive OS can browse the library through
 * [CarMediaSessionCallback].
 */
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    private lateinit var mediaLibrarySession: MediaLibrarySession
    @Inject lateinit var playerManager: ForgePlayerManager
    @Inject lateinit var carMediaSessionCallback: CarMediaSessionCallback

    override fun onCreate() {
        super.onCreate()

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaLibrarySession =
            MediaLibrarySession.Builder(this, playerManager.exoPlayer, carMediaSessionCallback)
                .setSessionActivity(pendingIntent)
                .setId("forge_and_fable_playback")
                .build()

        addSession(mediaLibrarySession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaLibrarySession.player
        if (player.playWhenReady) {
            // Keep playing in background \u2014 don't stop
        } else {
            stopSelf()
        }
    }

    override fun onDestroy() {
        playerManager.onPlaybackServiceDestroyed()
        mediaLibrarySession.release()
        carMediaSessionCallback.cancel()
        // Audit fix B4: do NOT release playerManager here. ForgePlayerManager
        // is a @Singleton (process-scoped) and tearing down its ExoPlayer on
        // service destroy would break subsequent PlaybackService recreations
        // (common on Android Auto connect/disconnect, system kill, memory
        // pressure). The singleton's lifecycle is the app process, not the
        // service. PlayerManager.release() is called explicitly from
        // ForgeAndFableApp.onTerminate() (where available) and from the
        // manager's own scope cancellation. Do not add it here.
        super.onDestroy()
    }
}

