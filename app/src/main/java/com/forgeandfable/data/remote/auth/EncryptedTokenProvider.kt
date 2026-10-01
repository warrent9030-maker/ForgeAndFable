package com.forgeandfable.data.remote.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Encrypted-at-rest implementation of [TokenProvider] using
 * AndroidX Security's EncryptedSharedPreferences.
 *
 * Replaces [RoomTokenProvider] in production builds.
 *
 * The stores are opened on first use and off the main thread: this object is
 * built during application start-up, and opening them means Keystore work.
 */
class EncryptedTokenProvider(
    context: Context,
) : TokenProvider {
    private val appContext = context.applicationContext

    private val torBoxPrefs by lazy {
        RecoverableEncryptedPreferences.open(appContext, TORBOX_PREFS_FILE)
    }

    private val realDebridPrefs by lazy {
        RecoverableEncryptedPreferences.open(appContext, REAL_DEBRID_PREFS_FILE)
    }

    override suspend fun getToken(): String? {
        return getToken(DebridProviderKey.TORBOX)
    }

    override suspend fun saveToken(token: String) {
        saveToken(DebridProviderKey.TORBOX, token)
    }

    override suspend fun clearToken() {
        clearToken(DebridProviderKey.TORBOX)
    }

    override suspend fun getToken(provider: DebridProviderKey): String? = withContext(Dispatchers.IO) {
        provider.prefs.getString(provider.prefKey, null)
    }

    override suspend fun saveToken(provider: DebridProviderKey, token: String) = withContext(Dispatchers.IO) {
        provider.prefs.edit { putString(provider.prefKey, token) }
    }

    override suspend fun clearToken(provider: DebridProviderKey) = withContext(Dispatchers.IO) {
        provider.prefs.edit { remove(provider.prefKey) }
    }

    private val DebridProviderKey.prefs: SharedPreferences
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
