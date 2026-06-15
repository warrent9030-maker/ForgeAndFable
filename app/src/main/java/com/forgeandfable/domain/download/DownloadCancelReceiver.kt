package com.forgeandfable.domain.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives the "Cancel" action from a download notification and flags the
 * download for cancellation. A broadcast is used instead of a started service
 * so the action works from the notification shade without tripping Android's
 * background service / foreground-service start restrictions.
 */
class DownloadCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CANCEL) return
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        if (itemId > 0L) {
            DownloadCancellations.cancel(itemId)
        }
    }

    companion object {
        const val ACTION_CANCEL = "com.forgeandfable.download.CANCEL"
        private const val EXTRA_ITEM_ID = "item_id"

        fun cancelIntent(context: Context, itemId: Long): Intent =
            Intent(context, DownloadCancelReceiver::class.java)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_ITEM_ID, itemId)
    }
}
