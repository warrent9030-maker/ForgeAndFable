package com.forgeandfable.data.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNetworkCapabilityPolicyTest {
    @Test
    fun requiresBothInternetAndValidatedCapabilities() {
        assertTrue(DownloadNetworkCapabilityPolicy.hasValidatedInternet(true, true))
        assertFalse(DownloadNetworkCapabilityPolicy.hasValidatedInternet(true, false))
        assertFalse(DownloadNetworkCapabilityPolicy.hasValidatedInternet(false, true))
    }
}
