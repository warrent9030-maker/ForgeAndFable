package com.forgeandfable.domain.scraper

/** Keystore-backed secret storage used by authenticated custom scrapers. */
interface ScraperSecretStore {
    suspend fun get(reference: String): String?

    suspend fun put(secret: String, existingReference: String? = null): String

    suspend fun remove(reference: String)
}

/** Safe default for non-Android/unit construction; authenticated requests fail closed. */
object EmptyScraperSecretStore : ScraperSecretStore {
    override suspend fun get(reference: String): String? = null

    override suspend fun put(secret: String, existingReference: String?): String =
        error("No encrypted scraper secret store is configured")

    override suspend fun remove(reference: String) = Unit
}
