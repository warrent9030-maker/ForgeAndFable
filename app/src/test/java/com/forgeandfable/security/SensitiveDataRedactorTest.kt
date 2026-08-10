package com.forgeandfable.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveDataRedactorTest {
    @Test
    fun durableUrlsRejectCredentialsAndSignedQueryParameters() {
        assertTrue(SensitiveDataRedactor.retainSafeUrl("https://cdn.example/book?signature=SYNTHETIC_SIGNATURE") != null)
        assertNull(SensitiveDataRedactor.retainBackupSafeUrl("https://cdn.example/book?signature=SYNTHETIC_SIGNATURE"))
        assertNull(SensitiveDataRedactor.retainSafeUrl("https://user:SYNTHETIC_PASSWORD@example/book"))
        assertTrue(SensitiveDataRedactor.retainSafeUrl("https://catalog.example/book?id=42") != null)
    }

    @Test
    fun diagnosticsRedactBearerBasicAndSignedValues() {
        val raw = "Authorization: Bearer SYNTHETIC_BEARER Basic SYNTHETIC_BASIC https://cdn.example/book?sig=SYNTHETIC_SIG"
        val redacted = SensitiveDataRedactor.redactMessage(raw).orEmpty()

        assertFalse(redacted.contains("SYNTHETIC_BEARER"))
        assertFalse(redacted.contains("SYNTHETIC_BASIC"))
        assertFalse(redacted.contains("SYNTHETIC_SIG"))
    }
}
