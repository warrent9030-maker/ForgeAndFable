package com.forgeandfable.domain.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import com.forgeandfable.MainActivity
import com.forgeandfable.R
import com.forgeandfable.domain.readaloud.ReadAloudController
import com.forgeandfable.security.SensitiveDataRedactor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.coroutines.resume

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
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaButtonHold: Job? = null
    @Inject lateinit var playerManager: ForgePlayerManager
    @Inject lateinit var carMediaSessionCallback: CarMediaSessionCallback
    @Inject lateinit var readAloudController: ReadAloudController
    @Inject lateinit var upNextController: UpNextController
    private var bookEndHold: Job? = null
    private var bookEndHeldItemId: Long? = null
    private val audiobookSessionPlayer: Player by lazy(::createAudiobookSessionPlayer)

    @OptIn(UnstableApi::class)
    private fun createAudiobookSessionPlayer(): Player = object : ForwardingPlayer(playerManager.exoPlayer) {
        override fun seekToPrevious() {
            if (playerManager.playbackState.value.hasChapters) {
                playerManager.seekToPreviousChapter()
            } else {
                super.seekToPrevious()
            }
        }

        override fun seekToPreviousMediaItem() {
            if (playerManager.playbackState.value.hasChapters) {
                playerManager.seekToPreviousChapterStart()
            } else {
                super.seekToPreviousMediaItem()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_OPEN_PLAYER
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaLibrarySession =
            MediaLibrarySession.Builder(this, sessionPlayer(), carMediaSessionCallback)
                .setSessionActivity(pendingIntent)
                .setId("forge_and_fable_playback")
                .build()

        addSession(mediaLibrarySession)

        // Read-aloud lends the session its own player while it runs, so the
        // notification, lock screen and headset buttons control speech; the
        // audiobook player comes back when it stops.
        serviceScope.launch {
            readAloudController.sessionPlayer.collect {
                val player = sessionPlayer()
                if (mediaLibrarySession.player !== player) mediaLibrarySession.player = player
            }
        }
    }

    private fun sessionPlayer(): Player = readAloudController.sessionPlayer.value ?: audiobookSessionPlayer

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        super.onUpdateNotification(session, startInForegroundRequired || holdThroughBookEnd(session))
    }

    /**
     * Media3 leaves the foreground when a book ends. With the app in the
     * background Android then refuses to let the service back in for the
     * next book, so Up next played on under the old book's notification and
     * without a foreground service (WAR-57). Instead the service stays in the
     * foreground until Up next has started the next book or let it go.
     */
    private fun holdThroughBookEnd(session: MediaSession): Boolean {
        if (bookEndHold?.isActive == true) return true
        val ended = session.player.playbackState == Player.STATE_ENDED
        if (!ended) bookEndHeldItemId = null
        val itemId = playerManager.playbackState.value.libraryItemId
        if (!BookEndForeground.shouldHold(ended, itemId, bookEndHeldItemId)) return false
        bookEndHeldItemId = itemId
        bookEndHold = serviceScope.launch {
            // Up next hears of the end a moment after Media3 does.
            val movingOn = withTimeoutOrNull(BookEndForeground.DECIDE_MS) { upNextController.movingOn.first { it } } != null
            if (movingOn) upNextController.movingOn.first { !it }
            bookEndHold = null
            val player = session.player
            // What Media3 itself would decide now: foreground only while playing.
            val playing = player.playWhenReady &&
                (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
            try {
                onUpdateNotification(session, playing)
            } catch (refused: IllegalStateException) {
                // Media3 guards its own calls the same way.
                Log.w(TAG, "Foreground refused after a book ended: ${SensitiveDataRedactor.describeError(refused)}")
            }
        }
        return true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val keyCode = intent?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) }?.keyCode
        if (MediaButtonForeground.shouldHold(
                action = intent?.action,
                keyCode = keyCode,
                playWhenReady = mediaLibrarySession.player.playWhenReady,
                alreadyHolding = mediaButtonHold?.isActive == true,
            )
        ) {
            holdForegroundForMediaButton()
        }
        // Media3 then hands the button to the session, which plays or resumes.
        return super.onStartCommand(intent, flags, startId)
    }

    /**
     * Goes foreground before a media button's Play runs (see [MediaButtonForeground]),
     * under the notification ID Media3 takes over as soon as playback starts. If
     * nothing plays, the hold is let go and Media3 redraws its own notification,
     * so the service never misses its foreground deadline.
     */
    @OptIn(UnstableApi::class)
    private fun holdForegroundForMediaButton() {
        try {
            ServiceCompat.startForeground(
                this,
                DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
                resumingNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } catch (refused: IllegalStateException) {
            Log.w(TAG, "Foreground refused for a media button: ${SensitiveDataRedactor.describeError(refused)}")
            return
        }
        mediaButtonHold = serviceScope.launch {
            val played = withTimeoutOrNull(MediaButtonForeground.RELEASE_AFTER_MS) {
                mediaLibrarySession.player.awaitPlayWhenReady()
            } != null
            if (!played) {
                ServiceCompat.stopForeground(this@PlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                onUpdateNotification(mediaLibrarySession, false)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun resumingNotification(): Notification {
        val channelId = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(channelId) == null) {
            // The channel Media3 creates for its own playback notification.
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    getString(androidx.media3.session.R.string.default_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val title = mediaLibrarySession.player.mediaMetadata.title ?: getString(R.string.app_name)
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText("Resuming…")
            .setContentIntent(mediaLibrarySession.sessionActivity)
            .setStyle(MediaStyleNotificationHelper.MediaStyle(mediaLibrarySession))
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private suspend fun Player.awaitPlayWhenReady() {
        if (playWhenReady) return
        suspendCancellableCoroutine { continuation ->
            val listener = object : Player.Listener {
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!playWhenReady) return
                    removeListener(this)
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            addListener(listener)
            continuation.invokeOnCancellation { removeListener(listener) }
        }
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
        serviceScope.cancel()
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

    private companion object {
        const val TAG = "PlaybackService"
    }
}
