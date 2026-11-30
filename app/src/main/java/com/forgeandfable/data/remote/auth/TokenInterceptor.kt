package com.forgeandfable.data.remote.auth

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/**
 * OkHttp interceptor that attaches the Bearer token to every
 * debrid API request. Reads the token for the configured provider.
 */
class TokenInterceptor(
    private val tokenProvider: DebridTokenProvider,
    private val provider: DebridProviderKey = DebridProviderKey.TORBOX,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        if (originalRequest.header("Authorization") != null) {
            return chain.proceed(originalRequest)
        }

        val token = runBlocking { tokenProvider.getToken(provider) }

        val request = if (token.isNullOrBlank()) {
            originalRequest
        } else {
            originalRequest.newBuilder()
                .addHeader("Authorization", "Bearer $token")
                .build()
        }
        return chain.proceed(request)
    }
}

enum class DebridProviderKey { TORBOX, REAL_DEBRID }

interface DebridTokenProvider {
    suspend fun getToken(provider: DebridProviderKey): String?
    suspend fun saveToken(provider: DebridProviderKey, token: String)
    suspend fun clearToken(provider: DebridProviderKey)
}

/** TorBox compatibility wrapper for existing call sites. */
interface TokenProvider : DebridTokenProvider {
    /**
     * Emits the credential revision, not the credentials themselves, on subscription and after writes.
     * Rapid writes may be conflated; observers should re-read the current credentials.
     */
    val tokenChanges: Flow<Long>

    suspend fun getToken(): String?
    suspend fun saveToken(token: String)
    suspend fun clearToken()

    override suspend fun getToken(provider: DebridProviderKey): String? =
        if (provider == DebridProviderKey.TORBOX) getToken() else null

    override suspend fun saveToken(provider: DebridProviderKey, token: String) {
        if (provider == DebridProviderKey.TORBOX) saveToken(token)
    }

    override suspend fun clearToken(provider: DebridProviderKey) {
        if (provider == DebridProviderKey.TORBOX) clearToken()
    }
}
