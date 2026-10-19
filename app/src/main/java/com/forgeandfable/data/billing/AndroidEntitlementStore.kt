package com.forgeandfable.data.billing

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

/** noBackupFilesDir excludes both the encrypted envelope and interrupted-write file from transfer. */
@Singleton
class AndroidEntitlementStore @Inject constructor(@ApplicationContext context: Context) : EntitlementStore {
    private val delegate = FileEntitlementStore(
        File(File(context.noBackupFilesDir, FileEntitlementStore.DIRECTORY_NAME), FileEntitlementStore.FILE_NAME),
        AesGcmEntitlementCipher(AndroidEntitlementKeyProvider()),
    )

    override suspend fun read(): EntitlementStoreRead = delegate.read()
    override suspend fun write(record: EntitlementRecord) = delegate.write(record)
}

internal class AndroidEntitlementKeyProvider : EntitlementKeyProvider {
    override fun key(create: Boolean): SecretKey {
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
    }
}
