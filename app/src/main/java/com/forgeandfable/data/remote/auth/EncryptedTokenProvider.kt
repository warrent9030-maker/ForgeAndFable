@file:Suppress("DEPRECATION")

package com.forgeandfable.data.remote.auth

import android.content.Context
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Encrypted-at-rest implementation of [TokenProvider] using
 * AndroidX Security's EncryptedSharedPreferences.
 *
 * Replaces [RoomTokenProvider] in production builds.
 */
class EncryptedTokenProvider(
    context: Context,
) : TokenProvider {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val torBoxPrefs = EncryptedSharedPreferences.create(
        context,
        TORBOX_PREFS_FILE,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val realDebridPrefs = EncryptedSharedPreferences.create(
        context,
        REAL_DEBRID_PREFS_FILE,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override suspend fun getToken(): String? {
        return getToken(DebridProviderKey.TORBOX)
    }

    override suspend fun saveToken(token: String) {
        saveToken(DebridProviderKey.TORBOX, token)
    }

    override suspend fun clearToken() {
        clearToken(DebridProviderKey.TORBOX)
    }

    override suspend fun getToken(provider: DebridProviderKey): String? {
        return provider.prefs.getString(provider.prefKey, null)
    }

    override suspend fun saveToken(provider: DebridProviderKey, token: String) {
        provider.prefs.edit { putString(provider.prefKey, token) }
    }

    override suspend fun clearToken(provider: DebridProviderKey) {
        provider.prefs.edit { remove(provider.prefKey) }
    }

    private val DebridProviderKey.prefs
        get() = when (this) {
            DebridProviderKey.TORBOX -> torBoxPrefs
            DebridProviderKey.REAL_DEBRID -> realDebridPrefs
        }

    companion object {
        private const val TORBOX_PREFS_FILE = "forge_torbox_secure"
        private const val REAL_DEBRID_PREFS_FILE = "forge_real_debrid_secure"
    }
}

private val DebridProviderKey.prefKey: String
    get() = when (this) {
        DebridProviderKey.TORBOX -> "torbox_api_token"
        DebridProviderKey.REAL_DEBRID -> "real_debrid_api_token"
    }
