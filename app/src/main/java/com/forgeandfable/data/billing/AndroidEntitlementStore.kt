package com.forgeandfable.data.billing

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** noBackupFilesDir excludes both the encrypted envelope and interrupted-write file from transfer. */
@Singleton
class AndroidEntitlementStore @Inject constructor(@ApplicationContext context: Context) : EntitlementStore {
    private val delegate = FileEntitlementStore(
        File(File(context.noBackupFilesDir, FileEntitlementStore.DIRECTORY_NAME), FileEntitlementStore.FILE_NAME),
        AndroidEntitlementCipher(),
    )

    override suspend fun read(): EntitlementStoreRead = delegate.read()
    override suspend fun write(record: EntitlementRecord) = delegate.write(record)
}

/** AES-GCM authenticates the whole record, including trial dates and acknowledgement work. */
internal class AndroidEntitlementCipher : EntitlementCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        cipher.updateAAD(HEADER)
        val iv = cipher.iv
        require(iv.size == IV_BYTES)
        return HEADER + iv + cipher.doFinal(plaintext)
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size > HEADER.size + IV_BYTES + 16)
        require(ciphertext.copyOfRange(0, HEADER.size).contentEquals(HEADER))
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, ciphertext, HEADER.size, IV_BYTES))
        cipher.updateAAD(HEADER)
        return cipher.doFinal(ciphertext, HEADER.size + IV_BYTES, ciphertext.size - HEADER.size - IV_BYTES)
    }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "Entitlement key unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    companion object {
        private const val KEY_ALIAS = "forge_fable_entitlements_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private val HEADER = byteArrayOf(0x46, 0x46, 0x45, 0x4e, 0x01)
    }
}
