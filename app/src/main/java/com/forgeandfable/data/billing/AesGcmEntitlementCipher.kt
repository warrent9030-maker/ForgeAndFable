package com.forgeandfable.data.billing

import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only encryption may create a key; a missing decryption key must fail closed. */
fun interface EntitlementKeyProvider {
    fun key(create: Boolean): SecretKey
}

/** Versioned authenticated envelope. The production cipher is host-testable with an injected key. */
class AesGcmEntitlementCipher(private val keys: EntitlementKeyProvider) : EntitlementCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keys.key(create = true))
        cipher.updateAAD(HEADER)
        val iv = cipher.iv
        require(iv.size == IV_BYTES)
        return HEADER + iv + cipher.doFinal(plaintext)
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size >= HEADER.size + IV_BYTES + TAG_BYTES)
        require(ciphertext.copyOfRange(0, HEADER.size).contentEquals(HEADER))
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keys.key(create = false), GCMParameterSpec(128, ciphertext, HEADER.size, IV_BYTES))
        cipher.updateAAD(HEADER)
        return cipher.doFinal(ciphertext, HEADER.size + IV_BYTES, ciphertext.size - HEADER.size - IV_BYTES)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private val HEADER = byteArrayOf(0x46, 0x46, 0x45, 0x4e, 0x01)
    }
}
