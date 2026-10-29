package com.forgeandfable.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import androidx.media3.session.MediaButtonReceiver
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.forgeandfable.MainActivity
import com.forgeandfable.R
import com.forgeandfable.domain.player.ForgePlayerManager
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The "Now playing" home-screen widget: the playing or last-played audiobook
 * with play/pause and rewind. The app redraws it when [NowPlayingWidgetModel]
 * changes; the system only asks on placement and resize.
 */
@AndroidEntryPoint
class NowPlayingWidgetProvider : AppWidgetProvider() {
    @Inject lateinit var playerManager: ForgePlayerManager

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        renderAsync(context, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        renderAsync(context, intArrayOf(appWidgetId))
    }

    private fun renderAsync(context: Context, ids: IntArray) {
        val model = NowPlayingWidgetMapper.from(playerManager.playbackState.value)
        val pending = goAsync()
        widgetScope.launch {
            try {
                NowPlayingWidgetRenderer.render(context, ids, model)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * The widget's buttons. Not exported, unlike the provider, which the system
 * must reach; other apps can't send these.
 */
@AndroidEntryPoint
class NowPlayingWidgetActionReceiver : BroadcastReceiver() {
    @Inject lateinit var playerManager: ForgePlayerManager

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PLAY_PAUSE -> {
                val pending = goAsync()
                widgetScope.launch {
                    try {
                        playPause(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_REWIND -> if (playerManager.playbackState.value.libraryItemId != null) {
                playerManager.seekBy(-playerManager.rewindSeconds() * 1_000L)
            }
        }
    }

    /**
     * A cold start (the app was killed) restores the last book, paused, in the
     * background; give that a moment so Play continues it. With nothing to
     * restore, hand Play to Media3, which resumes through the same path as
     * headphones (onPlaybackResumption).
     */
    private suspend fun playPause(context: Context) {
        val loaded = withTimeoutOrNull(RESTORE_WAIT_MS) {
            playerManager.playbackState.first { it.libraryItemId != null }
        }
        if (loaded != null) {
            playerManager.togglePlayPause()
        } else {
            context.sendBroadcast(mediaPlayIntent(context))
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.forgeandfable.widget.PLAY_PAUSE"
        const val ACTION_REWIND = "com.forgeandfable.widget.REWIND"
        private const val RESTORE_WAIT_MS = 3_000L

        @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
        private fun mediaPlayIntent(context: Context) = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setClass(context, MediaButtonReceiver::class.java)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
    }
}

/** Redraws every placed widget whenever what it shows changes. */
@Singleton
class NowPlayingWidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playerManager: ForgePlayerManager,
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            playerManager.playbackState
                .map(NowPlayingWidgetMapper::from)
                .distinctUntilChanged()
                .collect { model ->
                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(ComponentName(context, NowPlayingWidgetProvider::class.java))
                    if (ids.isNotEmpty()) NowPlayingWidgetRenderer.render(context, ids, model)
                }
        }
    }
}

internal object NowPlayingWidgetRenderer {
    /** Below this width the small layout (cover, title, play) is used. */
    private const val MEDIUM_MIN_WIDTH_DP = 180
    private const val COVER_PX = 192

    suspend fun render(context: Context, ids: IntArray, model: NowPlayingWidgetModel) {
        val cover = withContext(Dispatchers.IO) { loadCover(context, model.coverUrl) }
        val manager = AppWidgetManager.getInstance(context)
        ids.forEach { id ->
            val minWidth = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, MEDIUM_MIN_WIDTH_DP)
            manager.updateAppWidget(id, views(context, model, cover, small = minWidth < MEDIUM_MIN_WIDTH_DP))
        }
    }

    private fun views(context: Context, model: NowPlayingWidgetModel, cover: Bitmap?, small: Boolean): RemoteViews {
        val layout = if (small) R.layout.widget_now_playing_small else R.layout.widget_now_playing
        return RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.widget_title, model.title)
            if (cover != null) setImageViewBitmap(R.id.widget_cover, cover) else setImageViewResource(R.id.widget_cover, R.drawable.widget_ic_book)
            setImageViewResource(R.id.widget_play_pause, if (model.isPlaying) R.drawable.widget_ic_pause else R.drawable.widget_ic_play)
            setContentDescription(R.id.widget_play_pause, model.playPauseDescription)
            setOnClickPendingIntent(R.id.widget_play_pause, action(context, NowPlayingWidgetActionReceiver.ACTION_PLAY_PAUSE, 1))
            // The cover and text open the player, or the library when there is nothing to resume.
            val open = openApp(context, if (model.hasBook) MainActivity.WIDGET_OPEN_PLAYER else MainActivity.WIDGET_OPEN_LIBRARY)
            setOnClickPendingIntent(R.id.widget_cover, open)
            setOnClickPendingIntent(R.id.widget_title, open)
            if (!small) {
                setTextViewText(R.id.widget_author, model.author)
                setOnClickPendingIntent(R.id.widget_text, open)
                setViewVisibility(R.id.widget_progress, if (model.progressPercent != null) View.VISIBLE else View.GONE)
                setProgressBar(R.id.widget_progress, 100, model.progressPercent ?: 0, false)
                model.progressDescription?.let { setContentDescription(R.id.widget_progress, it) }
                setViewVisibility(R.id.widget_rewind, if (model.hasBook) View.VISIBLE else View.GONE)
                setOnClickPendingIntent(R.id.widget_rewind, action(context, NowPlayingWidgetActionReceiver.ACTION_REWIND, 2))
            }
        }
    }

    private fun action(context: Context, action: String, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, NowPlayingWidgetActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp(context: Context, target: String): PendingIntent = PendingIntent.getActivity(
        context,
        if (target == MainActivity.WIDGET_OPEN_PLAYER) 3 else 4,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_WIDGET_OPEN, target),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * A local cover, or a remote one only if the image loader already has it
     * on disk: the widget never touches the network.
     */
    @OptIn(ExperimentalCoilApi::class)
    private fun loadCover(context: Context, url: String?): Bitmap? = runCatching {
        val file = when {
            url == null -> null
            url.startsWith("file://") -> url.toUri().path?.let(::File)
            url.startsWith("/") -> File(url)
            else -> context.imageLoader.diskCache?.openSnapshot(url)?.use { it.data.toFile() }
        } ?: return null
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= COVER_PX && bounds.outHeight / (sample * 2) >= COVER_PX) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}

private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
