@file:Suppress("DEPRECATION")

package com.forgeandfable.data.remote.auth

import android.content.Context
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.forgeandfable.domain.scraper.ScraperSecretStore
import java.util.UUID

/**
 * Stores custom scraper credentials separately from the Room scraper definition.
 * References are opaque UUIDs; the credential value never enters the database or backup DTO.
 */
class EncryptedScraperSecretStore(
    context: Context,
) : ScraperSecretStore {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val preferences = EncryptedSharedPreferences.create(
        context,
        PREFS_FILE,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override suspend fun get(reference: String): String? =
        reference.trim().takeIf(String::isNotEmpty)?.let { preferences.getString(it, null) }

    override suspend fun put(secret: String, existingReference: String?): String {
        require(secret.isNotBlank()) { "Scraper credential is empty" }
        val reference = existingReference?.trim()?.takeIf(String::isNotEmpty)
            ?: UUID.randomUUID().toString()
        preferences.edit { putString(reference, secret) }
        return reference
    }

    override suspend fun remove(reference: String) {
        preferences.edit { remove(reference) }
    }

    private companion object {
        const val PREFS_FILE = "forge_scraper_secure"
    }
}
