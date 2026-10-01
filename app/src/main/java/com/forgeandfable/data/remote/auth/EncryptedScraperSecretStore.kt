package com.forgeandfable.data.remote.auth

import android.content.Context
import androidx.core.content.edit
import com.forgeandfable.domain.scraper.ScraperSecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Stores custom scraper credentials separately from the Room scraper definition.
 * References are opaque UUIDs; the credential value never enters the database or backup DTO.
 *
 * The store is opened on first use and off the main thread: this object is
 * built during application start-up, and opening it means Keystore work.
 */
class EncryptedScraperSecretStore(
    context: Context,
) : ScraperSecretStore {
    private val appContext = context.applicationContext

    private val preferences by lazy {
        RecoverableEncryptedPreferences.open(appContext, PREFS_FILE)
    }

    override suspend fun get(reference: String): String? = withContext(Dispatchers.IO) {
        reference.trim().takeIf(String::isNotEmpty)?.let { preferences.getString(it, null) }
    }

    override suspend fun put(secret: String, existingReference: String?): String {
        require(secret.isNotBlank()) { "Source credential is empty" }
        val reference = existingReference?.trim()?.takeIf(String::isNotEmpty)
            ?: UUID.randomUUID().toString()
        withContext(Dispatchers.IO) { preferences.edit { putString(reference, secret) } }
        return reference
    }

    override suspend fun remove(reference: String) = withContext(Dispatchers.IO) {
        preferences.edit { remove(reference) }
    }

    private companion object {
        const val PREFS_FILE = "forge_scraper_secure"
    }
}
