package com.forgeandfable.data.billing

import javax.crypto.AEADBadTagException
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AesGcmEntitlementCipherTest {
    private val key = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")

    @Test fun `production envelope authenticates and roundtrips bytes`() {
        val requests = mutableListOf<Boolean>()
        val cipher = AesGcmEntitlementCipher { create -> requests += create; key }
        val original = "synthetic-private-payload".toByteArray()
        assertArrayEquals(original, cipher.decrypt(cipher.encrypt(original)))
        assertEquals(listOf(true, false), requests)
    }

    @Test fun `empty plaintext is still an authenticated valid envelope`() {
        val cipher = AesGcmEntitlementCipher { key }
        assertArrayEquals(byteArrayOf(), cipher.decrypt(cipher.encrypt(byteArrayOf())))
    }

    @Test fun `missing decryption key is never recreated`() {
        val encrypted = AesGcmEntitlementCipher { key }.encrypt("test".toByteArray())
        val requests = mutableListOf<Boolean>()
        val cipher = AesGcmEntitlementCipher { create -> requests += create; throw IllegalStateException("key unavailable") }
        assertTrue(runCatching { cipher.decrypt(encrypted) }.isFailure)
        assertEquals(listOf(false), requests)
    }

    @Test fun `different key cannot decrypt prior ownership`() {
        val encrypted = AesGcmEntitlementCipher { key }.encrypt("test".toByteArray())
        val wrong = SecretKeySpec(ByteArray(32) { (it + 2).toByte() }, "AES")
        val failure = runCatching { AesGcmEntitlementCipher { wrong }.decrypt(encrypted) }.exceptionOrNull()
        assertTrue(failure is AEADBadTagException)
    }

    @Test fun `header version tampering fails closed before key access`() {
        val encrypted = AesGcmEntitlementCipher { key }.encrypt("test".toByteArray())
        encrypted[4] = 2
        var requestedKey = false
        val cipher = AesGcmEntitlementCipher { requestedKey = true; key }
        assertTrue(runCatching { cipher.decrypt(encrypted) }.isFailure)
        assertEquals(false, requestedKey)
    }

    @Test fun `IV payload and authentication tag tampering are rejected`() {
        val cipher = AesGcmEntitlementCipher { key }
        val encrypted = cipher.encrypt("test".toByteArray())
        for (index in listOf(5, 17, encrypted.lastIndex)) {
            val tampered = encrypted.copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() }
            assertTrue(runCatching { cipher.decrypt(tampered) }.exceptionOrNull() is AEADBadTagException)
        }
    }

    @Test fun `truncated ciphertext is rejected`() {
        val cipher = AesGcmEntitlementCipher { key }
        for (size in 0..32) {
            assertTrue(runCatching { cipher.decrypt(ByteArray(size)) }.isFailure)
        }
    }
}
