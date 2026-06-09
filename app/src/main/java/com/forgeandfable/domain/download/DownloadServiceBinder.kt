package com.forgeandfable.domain.download

import android.content.Context
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadServiceBinder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val lastProgressSentAt = ConcurrentHashMap<Long, Long>()

    fun startDownload(itemId: Long, title: String) {
        lastProgressSentAt.remove(itemId)
        ContextCompat.startForegroundService(
            context,
            DownloadService.startIntent(context, itemId, title),
        )
    }

    fun notifyProgress(itemId: Long, progress: Float, bytesRead: Long, totalBytes: Long) {
        val now = System.currentTimeMillis()
        val previous = lastProgressSentAt[itemId] ?: 0L
        if (progress < 1f && now - previous < 250L) return
        lastProgressSentAt[itemId] = now
        ContextCompat.startForegroundService(
            context,
            DownloadService.progressIntent(context, itemId, progress, bytesRead, totalBytes),
        )
    }

    fun completeDownload(itemId: Long) {
        lastProgressSentAt.remove(itemId)
        ContextCompat.startForegroundService(context, DownloadService.completeIntent(context, itemId))
    }

    fun failDownload(itemId: Long, errorMessage: String) {
        lastProgressSentAt.remove(itemId)
        ContextCompat.startForegroundService(context, DownloadService.failIntent(context, itemId, errorMessage))
    }

    fun cancelDownload(itemId: Long) {
        lastProgressSentAt.remove(itemId)
        ContextCompat.startForegroundService(context, DownloadService.cancelIntent(context, itemId))
    }
}
