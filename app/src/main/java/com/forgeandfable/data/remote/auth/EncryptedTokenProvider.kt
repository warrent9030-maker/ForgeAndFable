package com.forgeandfable.data.remote.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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

    // One Keystore read per provider per process. OkHttp interceptors call
    // getToken for every request, and each uncached read is disk + decrypt on
    // the calling thread. Writes go through here, so the cache cannot stale.
    private val tokens = CachingTokenStore { provider ->
        withContext(Dispatchers.IO) { provider.prefs.getString(provider.prefKey, null) }
    }

    override val tokenChanges: Flow<Unit> = tokens.changes

    override suspend fun getToken(): String? {
        return getToken(DebridProviderKey.TORBOX)
    }

    override suspend fun saveToken(token: String) {
        saveToken(DebridProviderKey.TORBOX, token)
    }

    override suspend fun clearToken() {
        clearToken(DebridProviderKey.TORBOX)
    }

    override suspend fun getToken(provider: DebridProviderKey): String? = tokens.get(provider)

    override suspend fun saveToken(provider: DebridProviderKey, token: String) = withContext(Dispatchers.IO) {
        provider.prefs.edit { putString(provider.prefKey, token) }
        tokens.put(provider, token)
    }

    override suspend fun clearToken(provider: DebridProviderKey) = withContext(Dispatchers.IO) {
        provider.prefs.edit { remove(provider.prefKey) }
        tokens.evict(provider)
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

/**
 * Memoizes [load] per provider and writes through on [put] and [evict].
 *
 * An absent token is cached too (as ""), so an unconfigured provider does not
 * re-open the encrypted store on every request. On a concurrent [put] or
 * [evict], a racing [get] publishes its loaded value with `putIfAbsent`, so a
 * completed write always wins the cache; a reader can hold a stale value at
 * worst until the write lands, which is the same ordering the store itself
 * offers.
 */
internal class CachingTokenStore(
    private val load: suspend (DebridProviderKey) -> String?,
) {
    private val cache = java.util.concurrent.ConcurrentHashMap<DebridProviderKey, String>()
    private val revision = MutableStateFlow(0L)
    val changes: Flow<Unit> = revision.map { Unit }

    suspend fun get(provider: DebridProviderKey): String? {
        cache[provider]?.let { return it.takeIf(String::isNotEmpty) }
        val token = load(provider).orEmpty()
        cache.putIfAbsent(provider, token)
        return cache.getValue(provider).takeIf(String::isNotEmpty)
    }

    fun put(provider: DebridProviderKey, token: String) {
        cache[provider] = token
        revision.update { it + 1 }
    }

    fun evict(provider: DebridProviderKey) {
        cache[provider] = ""
        revision.update { it + 1 }
    }
}
