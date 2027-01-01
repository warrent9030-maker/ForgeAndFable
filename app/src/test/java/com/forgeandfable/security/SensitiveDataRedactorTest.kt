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
        assertTrue(redacted.contains("Bearer [REDACTED]"))
        assertTrue(redacted.contains("Basic [REDACTED]"))
    }

    @Test
    fun diagnosticsRedactJsonInputBodies() {
        val redacted = SensitiveDataRedactor.redactMessage(
            """Unexpected JSON token: JSON input: {"download":"https://h.download.real-debrid.com/d/ABC/x.m4b"}""",
        ).orEmpty()

        assertTrue(redacted.contains("JSON input: [REDACTED]"))
        assertFalse(redacted.contains("ABC"))
        assertFalse(redacted.contains("x.m4b"))
        assertFalse(redacted.contains("real-debrid.com"))
    }

    @Test
    fun diagnosticsRedactPathBasedAndQueryTokenUrls() {
        val pathUrl = SensitiveDataRedactor.redactMessage(
            "Real-Debrid link https://h.download.real-debrid.com/d/DOWNLOAD123/SecretBook.m4b expired",
        ).orEmpty()
        assertTrue(pathUrl.contains("[URL]"))
        assertFalse(pathUrl.contains("DOWNLOAD123"))
        assertFalse(pathUrl.contains("SecretBook.m4b"))
        assertFalse(pathUrl.contains("real-debrid.com"))

        val queryUrl = SensitiveDataRedactor.redactMessage(
            "GET https://x.test/requestdl?token=abc failed",
        ).orEmpty()
        assertTrue(queryUrl.contains("[URL]"))
        assertFalse(queryUrl.contains("token=abc"))
        assertFalse(queryUrl.contains("x.test"))
    }
}
