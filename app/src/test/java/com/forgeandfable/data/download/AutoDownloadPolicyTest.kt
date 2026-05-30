package com.forgeandfable.data.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDownloadPolicyTest {

    @Test
    fun wifiAllowsAutoDownloadWithoutUserPreference() {
        assertTrue(
            AutoDownloadPolicy.canAutoDownload(
                allowMobileDataDownloads = true,
                isWifiConnected = true,
                hasInternetConnection = true,
            ),
        )
    }

    @Test
    fun wifiAllowsAutoDownloadWithoutMobileDataOptIn() {
        assertTrue(
            AutoDownloadPolicy.canAutoDownload(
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
                allowMobileDataDownloads = true,
                isWifiConnected = false,
                hasInternetConnection = false,
            ),
        )
    }

    @Test
    fun offlineDoesNotAutoDownloadEvenOnWifi() {
        assertFalse(
            AutoDownloadPolicy.canAutoDownload(
                allowMobileDataDownloads = true,
                isWifiConnected = true,
                hasInternetConnection = false,
            ),
        )
    }
}
