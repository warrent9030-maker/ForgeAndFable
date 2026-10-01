package com.forgeandfable.data.billing

import com.forgeandfable.domain.billing.TrialClockAnchor
import com.forgeandfable.domain.billing.TrialPolicy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class FileEntitlementStoreTest {
    @get:Rule val directory = TemporaryFolder()
    private val file get() = File(directory.root, FileEntitlementStore.FILE_NAME)

    @Test fun `missing private file represents unused trial`() = runTest {
        assertEquals(EntitlementStoreRead.Missing, FileEntitlementStore(file, TestCipher()).read())
    }

    @Test fun `whole envelope survives atomic encrypted roundtrip`() = runTest {
        val original = record()
        FileEntitlementStore(file, TestCipher()).write(original)
        val reloaded = FileEntitlementStore(file, TestCipher()).read() as EntitlementStoreRead.Loaded
        assertEquals(original, reloaded.record)
        val storedText = file.readBytes().toString(Charsets.UTF_8)
        assertFalse(storedText.contains("private-token"))
        assertFalse(storedText.contains("signed-private-payload"))
        assertFalse(storedText.contains("trialStartUtcMillis"))
        assertFalse(File(directory.root, "${file.name}.new").exists())
    }

    @Test fun `atomic replacement contains all acknowledgement changes`() = runTest {
        val store = FileEntitlementStore(file, TestCipher())
        val initial = record()
        store.write(initial)
        val updated = initial.copy(purchases = initial.purchases.map { it.copy(acknowledged = true) })
        store.write(updated)
        assertEquals(updated, (store.read() as EntitlementStoreRead.Loaded).record)
    }

    @Test fun `interrupted first write never masquerades as a missing unused trial`() = runTest {
        File(directory.root, "${file.name}.new").writeText("partial")
        assertEquals(EntitlementStoreRead.Unavailable, FileEntitlementStore(file, TestCipher()).read())
    }

    @Test fun `interrupted replacement preserves original committed record`() = runTest {
        val store = FileEntitlementStore(file, TestCipher())
        store.write(record())
        File(directory.root, "${file.name}.new").writeText("partial")
        assertEquals(record(), (store.read() as EntitlementStoreRead.Loaded).record)
    }

    @Test fun `corrupted ciphertext fails closed and is left unchanged`() = runTest {
        val store = FileEntitlementStore(file, TestCipher())
        store.write(record())
        val corrupt = file.readBytes().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        file.writeBytes(corrupt)
        assertEquals(EntitlementStoreRead.Unavailable, store.read())
        assertArrayEquals(corrupt, file.readBytes())
    }

    @Test fun `empty file never resets trial`() = runTest {
        file.writeBytes(byteArrayOf())
        assertEquals(EntitlementStoreRead.Unavailable, FileEntitlementStore(file, TestCipher()).read())
    }

    @Test fun `missing encryption key fails closed without mutating envelope`() = runTest {
        FileEntitlementStore(file, TestCipher()).write(record())
        val before = file.readBytes()
        val store = FileEntitlementStore(file, object : EntitlementCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = throw IOException("key unavailable")
            override fun decrypt(ciphertext: ByteArray): ByteArray = throw IOException("key unavailable")
        })
        assertEquals(EntitlementStoreRead.Unavailable, store.read())
        assertArrayEquals(before, file.readBytes())
    }

    @Test fun `future schema and malformed authenticated JSON fail closed`() = runTest {
        val cipher = TestCipher()
        val store = FileEntitlementStore(file, cipher)
        for (payload in listOf("{\"version\":2}", "not-json", "{\"trialStartUtcMillis\":42}", "{\"version\":1,\"unexpected\":true}")) {
            file.writeBytes(cipher.encrypt(payload.toByteArray()))
            assertEquals(EntitlementStoreRead.Unavailable, store.read())
        }
    }

    @Test fun `failed encryption cannot overwrite a previously committed trial`() = runTest {
        FileEntitlementStore(file, TestCipher()).write(record())
        val before = file.readBytes()
        val store = FileEntitlementStore(file, object : EntitlementCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = throw IOException("storage unavailable")
            override fun decrypt(ciphertext: ByteArray): ByteArray = error("unused")
        })
        var failed = false
        try { store.write(EntitlementRecord()) } catch (_: IOException) { failed = true }
        assertTrue(failed)
        assertArrayEquals(before, file.readBytes())
    }

    @Test fun `invalid trial duration cannot be persisted`() = runTest {
        var failed = false
        try {
            FileEntitlementStore(file, TestCipher()).write(record().copy(trialExpiryUtcMillis = 999))
        } catch (_: IllegalArgumentException) { failed = true }
        assertTrue(failed)
        assertFalse(file.exists())
    }

    private fun record() = EntitlementRecord(
        trialStartUtcMillis = 100_000,
        trialExpiryUtcMillis = TrialPolicy.expiry(100_000),
        clockAnchor = TrialClockAnchor(100_000, 1_000, "test-boot"),
        purchases = listOf(StoredLifetimePurchase(
            productId = "test-lifetime",
            packageName = "com.forgeandfable",
            purchaseToken = "private-token",
            signedData = "signed-private-payload",
            signature = "private-signature",
            acknowledged = false,
        )),
    )

    /** Test-only deterministic encryption seam, never linked into release. */
    private class TestCipher : EntitlementCipher {
        private val key = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
        private var nonce = 0
        override fun encrypt(plaintext: ByteArray): ByteArray {
            val iv = ByteArray(12).also { it[0] = (++nonce).toByte() }
            return Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
                iv + doFinal(plaintext)
            }
        }
        override fun decrypt(ciphertext: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ciphertext.copyOfRange(0, 12)))
            doFinal(ciphertext, 12, ciphertext.size - 12)
        }
    }
}
