package com.forgeandfable.data.download

object AutoDownloadPolicy {
    fun canAutoDownload(
        autoDownloadEnabled: Boolean,
        allowMobileDataDownloads: Boolean,
        isWifiConnected: Boolean,
        hasInternetConnection: Boolean,
    ): Boolean {
        if (!autoDownloadEnabled) return false
        if (isWifiConnected) return true
        return allowMobileDataDownloads && hasInternetConnection
    }
}
