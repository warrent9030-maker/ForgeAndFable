package com.forgeandfable.data.remote.auth

import kotlinx.coroutines.flow.flowOf

/**
 * Legacy no-op token provider retained for tests or old call sites.
 *
 * Production uses [EncryptedTokenProvider]; API keys must not be stored in Room.
 */
class RoomTokenProvider : TokenProvider {

    override val tokenChanges = flowOf(0L)

    override suspend fun getToken(): String? = null

    override suspend fun saveToken(token: String) = Unit

    override suspend fun clearToken() = Unit

    override suspend fun getToken(provider: DebridProviderKey): String? = null

    override suspend fun saveToken(provider: DebridProviderKey, token: String) = Unit

    override suspend fun clearToken(provider: DebridProviderKey) = Unit
}
