package com.forgeandfable.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeHttpLoggerTest {
    @Test
    fun redactRemovesProviderCredentialsFromUrlsAndHeaders() {
        val input = "https://api.torbox.app/requestdl?token=secret-token&torrent_id=12 Authorization: Bearer secret-header"
        val result = SafeHttpLogger.redact(input)
        assertFalse(result.contains("secret-token"))
        assertFalse(result.contains("secret-header"))
        assertTrue(result.contains("token=<redacted>"))
        assertTrue(result.contains("Bearer <redacted>"))
    }
}
