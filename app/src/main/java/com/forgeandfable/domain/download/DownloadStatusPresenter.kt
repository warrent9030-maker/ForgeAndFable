package com.forgeandfable.domain.download

import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus

/** Shared safe copy. Raw provider responses never become UI labels. */
object DownloadStatusPresenter {
    fun message(item: LibraryItemEntity): String = when (item.downloadStatus) {
        DownloadStatus.FAILED -> failure(item.downloadError) + when {
            !DownloadAttemptPolicy.isRetryEligible(item) -> " · open details to retry or choose another source"
            item.downloadError?.contains("foreground", true) == true -> " · automatic retry pending"
            else -> " · automatic retry ${item.retryCount + 1} of ${DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS} pending"
        }
        DownloadStatus.QUEUED -> "Queued · waiting for Android and an allowed connection"
        DownloadStatus.WAITING -> when {
            item.downloadError?.contains("Wi-Fi") == true -> "Waiting for Wi-Fi · resumes automatically"
            item.downloadError?.contains("internet connection") == true -> "Waiting for an internet connection · resumes automatically"
            item.downloadError?.contains("retry", true) == true -> "Retrying download · attempt ${item.retryCount} of ${DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS}"
            else -> "Provider is preparing the files · checking again automatically"
        }
        DownloadStatus.READY -> "Files ready at provider · download to keep offline"
        DownloadStatus.DOWNLOADING -> "Downloading to this device"
        DownloadStatus.PAUSED -> "Paused · resume when ready"
        DownloadStatus.DOWNLOADED -> "Available offline"
        DownloadStatus.NONE -> if (item.downloadCancellationRequested) "Download cancelled" else "Not downloaded"
    }

    fun failure(raw: String?): String {
        val message = raw.orEmpty().lowercase()
        return when {
            message.contains("401") || message.contains("403") || message.contains("api key") || message.contains("api token") || message.contains("unauthoriz") -> "Provider authorization failed. Check its credentials in Settings"
            message.contains("429") || message.contains("rate limit") -> "Provider is limiting requests"
            message.contains("space") || message.contains("enospc") -> "Not enough device storage. Free some space"
            message.contains("404") -> "The source file is no longer available"
            message.contains("choose") || message.contains("compatible") -> "Choose a compatible file in book details"
            message.contains("foreground") -> "Android could not start the download"
            message.contains("timeout") || message.contains("timed out") -> "The connection stopped responding"
            message.contains("http 5") || message.contains("unavailable") -> "Provider is temporarily unavailable"
            message.contains("network") || message.contains("connection") || message.contains("host") -> "The provider could not be reached. Check your connection"
            else -> "The download could not finish"
        }
    }
}
