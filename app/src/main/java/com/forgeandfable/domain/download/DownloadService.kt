package com.forgeandfable.domain.download

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@AndroidEntryPoint
class DownloadService : Service() {
    @Inject lateinit var notifications: DownloadNotificationManager

    private val activeDownloads = ConcurrentHashMap<Long, DownloadProgressState>()
    private val speedTrackers = ConcurrentHashMap<Long, DownloadProgressState.SpeedTracker>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_PROGRESS -> handleProgress(intent)
            ACTION_COMPLETE -> handleComplete(intent)
            ACTION_FAIL -> handleFail(intent)
            ACTION_CANCEL -> handleCancel(intent)
        }
        return START_STICKY
    }

    private fun handleStart(intent: Intent) {
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        if (itemId <= 0L) return
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Download" }
        DownloadCancellations.clear(itemId)
        val state = DownloadProgressState(itemId = itemId, title = title)
        activeDownloads[itemId] = state
        speedTrackers[itemId] = DownloadProgressState.SpeedTracker()
        startForeground(
            DownloadNotificationManager.SUMMARY_NOTIFICATION_ID,
            notifications.buildSummaryNotification(activeDownloads.values),
        )
        notifications.notifyItem(state)
        notifications.notifySummary(activeDownloads.values)
    }

    private fun handleProgress(intent: Intent) {
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        val current = activeDownloads[itemId] ?: return
        val bytesRead = intent.getLongExtra(EXTRA_BYTES_READ, -1L)
        val totalBytes = intent.getLongExtra(EXTRA_TOTAL_BYTES, -1L)
        val progress = intent.getFloatExtra(EXTRA_PROGRESS, current.progress).coerceIn(0f, 1f)
        val tracker = speedTrackers.getOrPut(itemId) { DownloadProgressState.SpeedTracker() }
        val speed = tracker.addSample(bytesRead)
        val state = current.copy(
            progress = progress,
            bytesRead = bytesRead,
            totalBytes = totalBytes,
            speedBytesPerSec = speed,
            etaSeconds = tracker.etaSeconds(totalBytes, bytesRead),
        )
        activeDownloads[itemId] = state
        notifications.notifyItem(state)
        notifications.notifySummary(activeDownloads.values)
    }

    private fun handleComplete(intent: Intent) {
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        activeDownloads.remove(itemId)
        speedTrackers.remove(itemId)
        DownloadCancellations.clear(itemId)
        notifications.cancelItem(itemId)
        updateSummaryOrStop()
    }

    private fun handleFail(intent: Intent) {
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        activeDownloads.remove(itemId)
        speedTrackers.remove(itemId)
        DownloadCancellations.clear(itemId)
        notifications.cancelItem(itemId)
        updateSummaryOrStop()
    }

    private fun handleCancel(intent: Intent) {
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        if (itemId <= 0L) return
        DownloadCancellations.cancel(itemId)
        activeDownloads[itemId]?.let { state ->
            activeDownloads[itemId] = state.copy(isCancelled = true)
            notifications.notifyItem(activeDownloads[itemId]!!)
        }
        notifications.cancelItem(itemId)
        activeDownloads.remove(itemId)
        speedTrackers.remove(itemId)
        updateSummaryOrStop()
    }

    private fun updateSummaryOrStop() {
        if (activeDownloads.isEmpty()) {
            notifications.cancelSummary()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            notifications.notifySummary(activeDownloads.values)
        }
    }

    companion object {
        private const val ACTION_START = "com.forgeandfable.download.START"
        private const val ACTION_PROGRESS = "com.forgeandfable.download.PROGRESS"
        private const val ACTION_COMPLETE = "com.forgeandfable.download.COMPLETE"
        private const val ACTION_FAIL = "com.forgeandfable.download.FAIL"
        private const val ACTION_CANCEL = "com.forgeandfable.download.CANCEL"
        private const val EXTRA_ITEM_ID = "item_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_PROGRESS = "progress"
        private const val EXTRA_BYTES_READ = "bytes_read"
        private const val EXTRA_TOTAL_BYTES = "total_bytes"
        private const val EXTRA_ERROR = "error"

        fun startIntent(context: Context, itemId: Long, title: String): Intent =
            Intent(context, DownloadService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_ITEM_ID, itemId)
                .putExtra(EXTRA_TITLE, title)

        fun progressIntent(context: Context, itemId: Long, progress: Float, bytesRead: Long, totalBytes: Long): Intent =
            Intent(context, DownloadService::class.java)
                .setAction(ACTION_PROGRESS)
                .putExtra(EXTRA_ITEM_ID, itemId)
                .putExtra(EXTRA_PROGRESS, progress)
                .putExtra(EXTRA_BYTES_READ, bytesRead)
                .putExtra(EXTRA_TOTAL_BYTES, totalBytes)

        fun completeIntent(context: Context, itemId: Long): Intent =
            Intent(context, DownloadService::class.java)
                .setAction(ACTION_COMPLETE)
                .putExtra(EXTRA_ITEM_ID, itemId)

        fun failIntent(context: Context, itemId: Long, errorMessage: String): Intent =
            Intent(context, DownloadService::class.java)
                .setAction(ACTION_FAIL)
                .putExtra(EXTRA_ITEM_ID, itemId)
                .putExtra(EXTRA_ERROR, errorMessage)

        fun cancelIntent(context: Context, itemId: Long): Intent =
            Intent(context, DownloadService::class.java)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_ITEM_ID, itemId)
    }
}
