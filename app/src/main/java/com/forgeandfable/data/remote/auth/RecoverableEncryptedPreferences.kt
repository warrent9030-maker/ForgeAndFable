@file:Suppress("DEPRECATION")

package com.forgeandfable.data.remote.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.forgeandfable.security.SensitiveDataRedactor
import java.security.KeyStore

/**
 * Opens a Keystore-backed preferences file, recovering when it can no longer
 * be decrypted.
 *
 * That happens in the field: a Keystore key is lost or invalidated, or the
 * encrypted file outlives the key that wrote it. Opening then throws, and
 * because these stores are created at startup the app would crash on every
 * launch with no way out but clearing its data. The contents are credentials
 * the user can type in again, so an unreadable store is discarded and replaced
 * with an empty one. Credentials are never written anywhere less protected.
 */
internal object RecoverableEncryptedPreferences {
    private const val TAG = "EncryptedPreferences"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    fun open(context: Context, fileName: String): SharedPreferences =
        runCatching { create(context, fileName) }
            // Once more untouched first: the Keystore can fail transiently, and
            // that must not cost the user their saved credentials.
            .recoverCatching { create(context, fileName) }
            .recoverCatching { firstError ->
                Log.w(TAG, "Encrypted store could not be opened; resetting it: ${SensitiveDataRedactor.describeError(firstError)}")
                context.deleteSharedPreferences(fileName)
                create(context, fileName)
            }
            .recoverCatching { secondError ->
                // The file was not the problem, so the master key is. Other
                // stores sharing it will fail to open and reset the same way.
                Log.w(TAG, "Encrypted store still unusable; resetting its master key: ${SensitiveDataRedactor.describeError(secondError)}")
                runCatching {
                    KeyStore.getInstance(ANDROID_KEYSTORE)
                        .apply { load(null) }
                        .deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                }
                context.deleteSharedPreferences(fileName)
                create(context, fileName)
            }
            .getOrThrow()

    private fun create(context: Context, fileName: String): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            fileName,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }
}
