package com.forgeandfable.data.remote.auth

import android.content.Context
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

    private val prefs = EncryptedSharedPreferences.create(
        context,
        PREFS_FILE,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override suspend fun getToken(): String? {
        return prefs.getString(KEY_API_TOKEN, null)
    }

    override suspend fun saveToken(token: String) {
        prefs.edit().putString(KEY_API_TOKEN, token).apply()
    }

    override suspend fun clearToken() {
        prefs.edit().remove(KEY_API_TOKEN).apply()
    }

    companion object {
        private const val PREFS_FILE = "forge_torbox_secure"
        private const val KEY_API_TOKEN = "torbox_api_token"
    }
}
