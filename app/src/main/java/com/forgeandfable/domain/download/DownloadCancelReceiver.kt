package com.forgeandfable.domain.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.WorkManager
import com.forgeandfable.data.repository.LibraryRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Persists notification cancellation before stopping the item's unique transfer work. */
@AndroidEntryPoint
class DownloadCancelReceiver : BroadcastReceiver() {
    @Inject lateinit var libraryRepository: LibraryRepository

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CANCEL) return
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        if (itemId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Room is the durable source of truth. Persist first so a replacement worker or
                // process restart cannot resume the transfer after WorkManager cancellation.
                libraryRepository.requestDownloadCancellation(itemId)
                WorkManager.getInstance(context).cancelUniqueWork(DebridDownloadRetryWorker.workName(itemId))
            } finally {
                pendingResult.finish()
            }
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
