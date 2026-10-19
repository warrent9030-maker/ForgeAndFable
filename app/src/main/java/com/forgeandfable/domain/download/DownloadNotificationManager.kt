package com.forgeandfable.domain.download

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import com.forgeandfable.MainActivity
import com.forgeandfable.R
import com.forgeandfable.data.local.entity.LibraryItemEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

@Singleton
class DownloadNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val summaryState = DownloadSummaryState { states ->
        if (states.isEmpty()) {
            NotificationManagerCompat.from(context).cancel(SUMMARY_NOTIFICATION_ID)
        } else {
            notifySummary(states)
        }
    }

    fun updateSummary(state: DownloadProgressState, force: Boolean = false) = summaryState.update(state, force)

    fun createChannels() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setSound(null, null)
            enableVibration(false)
            description = "Download progress for books and audiobooks"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun buildSummaryNotification(activeDownloads: Collection<DownloadProgressState>): Notification {
        val count = activeDownloads.size.coerceAtLeast(1)
        val title = if (count == 1) "Downloading 1 item" else "Downloading $count items"
        val text = activeDownloads.joinToString(limit = 3) { it.title }
            .ifBlank { "Preparing downloads" }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.InboxStyle().also { style ->
                activeDownloads.take(5).forEach { state ->
                    style.addLine("${state.title} · ${state.detail ?: if (state.hasKnownSize) formatPercent(state.progress) else "Preparing"}")
                }
            })
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setOngoing(activeDownloads.isNotEmpty())
            .setOnlyAlertOnce(true)
            .setContentIntent(openLibraryIntent())
        DownloadQueueControlPolicy.summaryNotificationActions(hasPausableItems = activeDownloads.isNotEmpty())
            .forEach { action -> builder.addAction(notificationAction(action)) }
        return builder.build()
    }

    fun buildItemNotification(state: DownloadProgressState): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(state.title)
            .setContentText(progressText(state))
            .setSubText("Forge & Fable")
            .setGroup(GROUP_KEY)
            .setOngoing(!state.isCancelled && !state.isPaused)
            .setOnlyAlertOnce(true)
            .setContentIntent(openLibraryIntent(state.itemId))
        DownloadQueueControlPolicy.itemNotificationActions(
            isPaused = state.isPaused,
            isCancelled = state.isCancelled,
        ).forEach { action -> builder.addAction(notificationAction(action, state.itemId)) }
        if (state.hasKnownSize) {
            builder.setProgress(100, (state.progress.coerceIn(0f, 1f) * 100).toInt(), false)
        } else if (!state.isPaused) {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    /**
     * Foreground notification for the download worker. The summary notification id
     * is reused so [setForeground] and [notifySummary] address the same notification.
     */
    fun foregroundInfo(activeDownloads: Collection<DownloadProgressState>): ForegroundInfo {
        val shared = summaryState.snapshot()
        val notification = buildSummaryNotification(shared.ifEmpty { activeDownloads.toList() })
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(SUMMARY_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(SUMMARY_NOTIFICATION_ID, notification)
        }
    }

    private fun notifySummary(activeDownloads: Collection<DownloadProgressState>) {
        if (!canPostNotifications()) return
        try {
            NotificationManagerCompat.from(context)
                .notify(SUMMARY_NOTIFICATION_ID, buildSummaryNotification(activeDownloads))
        } catch (_: SecurityException) {
            // Permission can be revoked between the check and notification post.
        }
    }

    fun notifyItem(state: DownloadProgressState) {
        if (!canPostNotifications()) return
        try {
            NotificationManagerCompat.from(context)
                .notify(notificationId(state.itemId), buildItemNotification(state))
        } catch (_: SecurityException) {
            // Permission can be revoked between the check and notification post.
        }
    }

    fun notifyPaused(item: LibraryItemEntity) {
        summaryState.remove(item.id)
        val progress = item.downloadProgress.coerceIn(0f, 1f)
        val totalBytes = item.fileSize.takeIf { it > 0L } ?: -1L
        val bytesRead = if (totalBytes > 0L) {
            (totalBytes * progress).roundToLong().coerceIn(0L, totalBytes)
        } else {
            -1L
        }
        notifyItem(
            DownloadProgressState(
                itemId = item.id,
                title = item.title,
                progress = progress,
                bytesRead = bytesRead,
                totalBytes = totalBytes,
                isPaused = true,
            ),
        )
    }

    /**
     * Posted when a debrid provider finishes caching a torrent the user asked
     * to stream. The wait can run for many minutes, so by the time it ends the
     * user has usually left the screen — without this they would have no way to
     * know the stream became playable.
     *
     * Alerts once, unlike the silent progress notifications: this is the end of
     * a wait the user is no longer watching.
     */
    fun notifyStreamReady(item: LibraryItemEntity) {
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Ready to play")
            .setContentText(item.title)
            .setSubText("Forge & Fable")
            .setGroup(GROUP_KEY)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openLibraryIntent())
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(streamReadyNotificationId(item.id), notification)
        } catch (_: SecurityException) {
            // Permission can be revoked between the check and notification post.
        }
    }

    fun notifyOutcome(item: LibraryItemEntity) {
        if (!canPostNotifications()) return
        val completed = item.downloadStatus == com.forgeandfable.domain.model.DownloadStatus.DOWNLOADED
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(item.title)
            .setContentText(DownloadStatusPresenter.message(item))
            .setStyle(NotificationCompat.BigTextStyle().bigText(DownloadStatusPresenter.message(item)))
            .setContentIntent(openLibraryIntent(item.id))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addAction(0, if (completed) "Open book" else "View download", openLibraryIntent(item.id))
        try {
            NotificationManagerCompat.from(context).notify(notificationId(item.id), builder.build())
        } catch (_: SecurityException) { }
    }

    fun cancelStreamReady(itemId: Long) {
        NotificationManagerCompat.from(context).cancel(streamReadyNotificationId(itemId))
    }

    fun cancelItem(itemId: Long) {
        summaryState.remove(itemId)
        NotificationManagerCompat.from(context).cancel(notificationId(itemId))
    }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    private fun openLibraryIntent(itemId: Long = 0L): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            // Audit fix L3: added FLAG_ACTIVITY_NEW_TASK so launching from a
            // non-Activity context (the NotificationManager trampoline) is
            // explicit. Required on API 33+ in some launcher paths.
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.OPEN_TAB_LIBRARY)
            if (itemId > 0L) putExtra(MainActivity.EXTRA_OPEN_ITEM, itemId)
            else putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
        }
        return PendingIntent.getActivity(
            context,
            (itemId % Int.MAX_VALUE).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notificationAction(
        action: DownloadNotificationAction,
        itemId: Long = 0L,
    ): NotificationCompat.Action {
        val (title, intent, requestCode) = when (action) {
            DownloadNotificationAction.PAUSE -> Triple(
                "Pause",
                DownloadCancelReceiver.pauseIntent(context, itemId),
                300_000 + (itemId % 100_000).toInt(),
            )
            DownloadNotificationAction.RESUME -> Triple(
                "Resume",
                DownloadCancelReceiver.resumeIntent(context, itemId),
                400_000 + (itemId % 100_000).toInt(),
            )
            DownloadNotificationAction.CANCEL -> Triple(
                "Cancel",
                DownloadCancelReceiver.cancelIntent(context, itemId),
                200_000 + (itemId % 100_000).toInt(),
            )
            DownloadNotificationAction.PAUSE_ALL -> Triple(
                "Pause all",
                DownloadCancelReceiver.pauseAllIntent(context),
                500_000,
            )
        }
        return NotificationCompat.Action(
            0,
            title,
            PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }

    private fun progressText(state: DownloadProgressState): String {
        if (state.isPaused) {
            return if (state.progress > 0f) "Paused · ${formatPercent(state.progress)}" else "Paused"
        }
        state.detail?.let { return it }
        if (!state.hasKnownSize) return if (state.bytesRead > 0L) "${formatBytes(state.bytesRead)} received" else "Connecting to download…"
        val speed = if (state.speedBytesPerSec > 0L) "${formatBytes(state.speedBytesPerSec)}/s" else "Calculating..."
        val eta = if (state.etaSeconds >= 0L) "ETA ${formatDuration(state.etaSeconds)}" else "ETA calculating"
        return "${formatBytes(state.bytesRead)} / ${formatBytes(state.totalBytes)} · $speed · $eta"
    }

    private fun formatPercent(progress: Float): String =
        "${(progress.coerceIn(0f, 1f) * 100).toInt()}%"

    private fun formatDuration(seconds: Long): String {
        val minutes = seconds / 60
        val remainingSeconds = seconds % 60
        return if (minutes > 0) "${minutes}m ${remainingSeconds}s" else "${remainingSeconds}s"
    }

    private fun formatBytes(bytes: Long): String {
        val units = listOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.lastIndex) {
            value /= 1024
            index++
        }
        return String.format(Locale.US, "%.1f %s", value, units[index])
    }

    companion object {
        const val CHANNEL_ID = "forge_downloads"
        const val GROUP_KEY = "forge_downloads_group"
        const val SUMMARY_NOTIFICATION_ID = 7300

        fun notificationId(itemId: Long): Int = 7400 + (itemId % 100_000).toInt()

        /** Offset well clear of [notificationId] so a ready-to-play alert never replaces a progress row. */
        fun streamReadyNotificationId(itemId: Long): Int = 207_400 + (itemId % 100_000).toInt()
    }
}
