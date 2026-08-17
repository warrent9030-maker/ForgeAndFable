package com.forgeandfable.domain.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Notification actions for the download queue. Cancel still persists its
 * durable marker before WorkManager is asked to stop; pause does the same
 * with [DownloadStatus.PAUSED] and never sets the cancellation flag.
 */
@AndroidEntryPoint
class DownloadCancelReceiver : BroadcastReceiver() {
    @Inject lateinit var downloadQueueController: DownloadQueueController

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_CANCEL -> {
                        val itemId = intent.itemId() ?: return@launch
                        downloadQueueController.cancelItem(itemId)
                    }
                    ACTION_PAUSE -> {
                        val itemId = intent.itemId() ?: return@launch
                        downloadQueueController.pauseItem(itemId)
                    }
                    ACTION_RESUME -> {
                        val itemId = intent.itemId() ?: return@launch
                        downloadQueueController.resumeItem(itemId)
                    }
                    ACTION_PAUSE_ALL -> downloadQueueController.pauseAll()
                    ACTION_RESUME_ALL -> downloadQueueController.resumeAll()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_CANCEL = "com.forgeandfable.download.CANCEL"
        const val ACTION_PAUSE = "com.forgeandfable.download.PAUSE"
        const val ACTION_RESUME = "com.forgeandfable.download.RESUME"
        const val ACTION_PAUSE_ALL = "com.forgeandfable.download.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.forgeandfable.download.RESUME_ALL"
        private const val EXTRA_ITEM_ID = "item_id"

        fun cancelIntent(context: Context, itemId: Long): Intent =
            intent(context, ACTION_CANCEL, itemId)

        fun pauseIntent(context: Context, itemId: Long): Intent =
            intent(context, ACTION_PAUSE, itemId)

        fun resumeIntent(context: Context, itemId: Long): Intent =
            intent(context, ACTION_RESUME, itemId)

        fun pauseAllIntent(context: Context): Intent =
            Intent(context, DownloadCancelReceiver::class.java).setAction(ACTION_PAUSE_ALL)

        fun resumeAllIntent(context: Context): Intent =
            Intent(context, DownloadCancelReceiver::class.java).setAction(ACTION_RESUME_ALL)

        private fun intent(context: Context, action: String, itemId: Long): Intent =
            Intent(context, DownloadCancelReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_ITEM_ID, itemId)

        private fun Intent.itemId(): Long? =
            getLongExtra(EXTRA_ITEM_ID, -1L).takeIf { it > 0L }
    }
}
