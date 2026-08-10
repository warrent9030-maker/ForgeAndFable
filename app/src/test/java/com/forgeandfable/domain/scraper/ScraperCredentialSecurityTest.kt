package com.forgeandfable.domain.scraper

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScraperCredentialSecurityTest {
    private val store = FakeScraperSecretStore()
    private val server = MockWebServer()

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun apiKeyBearerAndBasicCredentialsMoveOutOfPersistedConfig() = runTest {
        listOf(
            AuthType.API_KEY to "SYNTHETIC_API_KEY",
            AuthType.BEARER to "SYNTHETIC_BEARER_TOKEN",
            AuthType.BASIC to "SYNTHETIC_BASIC_CREDENTIAL",
        ).forEach { (type, secret) ->
            val secured = ScraperConfigSecurity.secureForPersistence(
                entity(auth = authJson(type, secret), id = 8L),
                store,
            ).entity
            val contract = JsonScraperParser.parse(secured.configJson)

            assertNotNull(contract)
            assertEquals("", contract?.auth?.key)
            assertNotNull(contract?.auth?.secretRef)
            assertEquals(secret, store.get(contract!!.auth!!.secretRef!!))
            assertFalse(secured.configJson.contains(secret))
        }
    }

    @Test
    fun unauthenticatedConfigHasNoSecretReference() = runTest {
        val secured = ScraperConfigSecurity.secureForPersistence(
            entity(auth = authJson(AuthType.NONE, ""), id = 9L),
            store,
        ).entity

        assertNull(JsonScraperParser.parse(secured.configJson)?.auth?.secretRef)
        assertEquals(ScraperStatus.ACTIVE, secured.status)
    }

    @Test
    fun legacyInlineConfigMigrationPreservesSecretOnlyInEncryptedStore() = runTest {
        val legacy = entity(auth = authJson(AuthType.API_KEY, "SYNTHETIC_LEGACY_SECRET"), id = 42L)
        val result = ScraperConfigSecurity.secureForPersistence(legacy, store)
        val persisted = result.entity

        assertFalse(persisted.configJson.contains("SYNTHETIC_LEGACY_SECRET"))
        assertEquals(
            "SYNTHETIC_LEGACY_SECRET",
            store.get(JsonScraperParser.parse(persisted.configJson)!!.auth!!.secretRef!!),
        )
        assertEquals(ScraperStatus.ACTIVE, persisted.status)
    }

    @Test
    fun malformedLegacyAuthFailsClosedWithoutRetainingInput() = runTest {
        val result = ScraperConfigSecurity.secureForPersistence(
            entity(auth = "{\"type\":\"api-key\",\"key\":\"SYNTHETIC_BAD_SECRET\"", id = 10L),
            store,
        ).entity

        assertEquals(ScraperStatus.ERROR, result.status)
        assertEquals(ScraperConfigSecurity.MALFORMED_CONFIG_MESSAGE, result.errorMessage)
        assertFalse(result.configJson.contains("SYNTHETIC_BAD_SECRET"))
    }

    @Test
    fun credentialInLegacyHeaderFailsClosedWithoutRetainingInput() = runTest {
        val result = ScraperConfigSecurity.secureForPersistence(
            entity(auth = "null", id = 12L).copy(
                configJson = entity(auth = "null", id = 12L).configJson.replace(
                    "\"auth\":null",
                    "\"auth\":null,\"headers\":{\"Authorization\":\"Bearer SYNTHETIC_HEADER_SECRET\"}",
                ),
            ),
            store,
        ).entity

        assertEquals(ScraperStatus.ERROR, result.status)
        assertEquals(ScraperConfigSecurity.EMBEDDED_CREDENTIAL_MESSAGE, result.errorMessage)
        assertFalse(result.configJson.contains("SYNTHETIC_HEADER_SECRET"))
    }

    @Test
    fun backupAndRestoreNeverReintroduceScraperSecret() = runTest {
        val legacy = entity(auth = authJson(AuthType.BEARER, "SYNTHETIC_BACKUP_SECRET"), id = 11L)
        val backupJson = ScraperConfigSecurity.sanitizeForBackupJson(legacy.configJson)
        val restored = ScraperConfigSecurity.restoreFromBackup(legacy.copy(configJson = backupJson))

        assertFalse(backupJson.contains("SYNTHETIC_BACKUP_SECRET"))
        assertFalse(restored.configJson.contains("SYNTHETIC_BACKUP_SECRET"))
        assertNull(JsonScraperParser.parse(restored.configJson)?.auth?.secretRef)
        assertEquals(ScraperStatus.ERROR, restored.status)
        assertEquals(ScraperConfigSecurity.RESTORED_CREDENTIAL_MESSAGE, restored.errorMessage)
    }

    @Test
    fun engineReadsApiKeyBearerAndBasicSecretsFromEncryptedStoreAndLeavesNoneUnauthenticated() = runTest {
        server.start()
        val variants = listOf(
            AuthType.API_KEY to ("X-Provider-Key" to "SYNTHETIC_API_KEY"),
            AuthType.BEARER to ("Authorization" to "Bearer SYNTHETIC_BEARER"),
            AuthType.BASIC to ("Authorization" to "Basic SYNTHETIC_BASIC"),
            AuthType.NONE to ("" to ""),
        )

        variants.forEach { (type, expected) ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("[]"))
            val secret = expected.second
                .removePrefix("Bearer ")
                .removePrefix("Basic ")
            val raw = entity(auth = authJson(type, secret, expected.first), id = 0L)
            val secured = ScraperConfigSecurity.secureForPersistence(raw, store).entity.copy(id = 7L)
            val result = ScraperEngine(
                OkHttpClient(),
                allowPrivateHosts = true,
                secretStore = store,
            ).search(secured, "test")

            assertTrue(result.isSuccess)
            val request = server.takeRequest()
            if (type == AuthType.NONE) {
                assertNull(request.getHeader("Authorization"))
                assertNull(request.getHeader("X-Provider-Key"))
            } else {
                assertEquals(expected.second, request.getHeader(expected.first))
            }
        }
    }

    private fun entity(auth: String, id: Long): ScraperConfigEntity = ScraperConfigEntity(
        id = id,
        name = "Test source",
        configJson = """
            {"name":"Test source","baseUrl":"${server.url("/").toString().trimEnd('/')}","auth":$auth,"endpoints":{"search":{"path":"/search","responseMapping":{"titlePath":"$.title","authorPath":"$.author"}}}}
        """.trimIndent(),
        sourceType = ScraperSourceType.PASTED_JSON,
        status = ScraperStatus.ACTIVE,
    )

    private fun authJson(type: AuthType, secret: String, headerName: String = "Authorization"): String =
        "{\"type\":\"${type.serializedName}\",\"key\":\"$secret\",\"headerName\":\"$headerName\"}"

    private val AuthType.serializedName: String
        get() = when (this) {
            AuthType.API_KEY -> "api-key"
            AuthType.BEARER -> "bearer"
            AuthType.BASIC -> "basic"
            AuthType.NONE -> "none"
        }

    private class FakeScraperSecretStore : ScraperSecretStore {
        private val values = mutableMapOf<String, String>()
        private var next = 0

        override suspend fun get(reference: String): String? = values[reference]

        override suspend fun put(secret: String, existingReference: String?): String {
            val reference = existingReference ?: "ref-${++next}"
            values[reference] = secret
            return reference
        }

        override suspend fun remove(reference: String) {
            values.remove(reference)
        }
    }
}
