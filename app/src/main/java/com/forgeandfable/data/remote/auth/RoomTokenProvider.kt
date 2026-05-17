package com.forgeandfable.data.remote.auth

import com.forgeandfable.data.local.dao.UserSettingsDao

/**
 * Reads the TorBox API key from Room (UserSettings).  In production
 * the key should be encrypted-at-rest; this is a minimal implementation.
 */
class RoomTokenProvider(
    private val userSettingsDao: UserSettingsDao,
) : TokenProvider {

    override suspend fun getToken(): String? {
        val settings = userSettingsDao.get() ?: return null
        return settings.torBoxApiKey.ifBlank { null }
    }

    override suspend fun saveToken(token: String) {
        val settings = userSettingsDao.get()
        if (settings != null) {
            userSettingsDao.upsert(settings.copy(torBoxApiKey = token))
        }
    }

    override suspend fun clearToken() {
        val settings = userSettingsDao.get()
        if (settings != null) {
            userSettingsDao.upsert(settings.copy(torBoxApiKey = ""))
        }
    }
}
