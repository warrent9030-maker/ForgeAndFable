package com.forgeandfable.data.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDownloadPolicyTest {

    @Test
    fun disabledAutoDownloadNeverAllowsDownload() {
        assertFalse(
            AutoDownloadPolicy.canAutoDownload(
                autoDownloadEnabled = false,
                allowMobileDataDownloads = true,
                isWifiConnected = true,
                hasInternetConnection = true,
            ),
        )
    }

    @Test
    fun wifiAllowsAutoDownloadWhenEnabled() {
        assertTrue(
            AutoDownloadPolicy.canAutoDownload(
                autoDownloadEnabled = true,
                allowMobileDataDownloads = false,
                isWifiConnected = true,
                hasInternetConnection = true,
            ),
        )
    }

    @Test
    fun mobileDataAllowsAutoDownloadOnlyWhenOptedInAndOnline() {
        assertTrue(
            AutoDownloadPolicy.canAutoDownload(
                autoDownloadEnabled = true,
                allowMobileDataDownloads = true,
                isWifiConnected = false,
                hasInternetConnection = true,
            ),
        )
    }

    @Test
    fun mobileDataDoesNotAutoDownloadWhenUserHasNotOptedIn() {
        assertFalse(
            AutoDownloadPolicy.canAutoDownload(
                autoDownloadEnabled = true,
                allowMobileDataDownloads = false,
                isWifiConnected = false,
                hasInternetConnection = true,
            ),
        )
    }

    @Test
    fun offlineDoesNotAutoDownloadEvenWhenMobileDataIsAllowed() {
        assertFalse(
            AutoDownloadPolicy.canAutoDownload(
                autoDownloadEnabled = true,
                allowMobileDataDownloads = true,
                isWifiConnected = false,
                hasInternetConnection = false,
            ),
        )
    }
}
