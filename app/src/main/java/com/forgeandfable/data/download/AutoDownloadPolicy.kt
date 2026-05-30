package com.forgeandfable.data.download

object AutoDownloadPolicy {
    fun canAutoDownload(
        allowMobileDataDownloads: Boolean,
        isWifiConnected: Boolean,
        hasInternetConnection: Boolean,
    ): Boolean {
        if (!hasInternetConnection) return false
        if (isWifiConnected) return true
        return allowMobileDataDownloads
    }
}
