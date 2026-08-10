package com.forgeandfable.domain.scraper

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.security.SensitiveDataRedactor
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The only boundary that turns a user-provided scraper contract into a persisted contract.
 * Inline credentials are moved into [ScraperSecretStore] before the entity is written.
 */
object ScraperConfigSecurity {
    const val CREDENTIAL_REQUIRED_MESSAGE =
        "Credentials are required for this source. Re-enter them to use the source."
    const val RESTORED_CREDENTIAL_MESSAGE =
        "Credentials were not included in the backup. Re-enter them to use this source."
    const val MALFORMED_CONFIG_MESSAGE =
        "This source configuration is malformed and must be imported again."
    const val EMBEDDED_CREDENTIAL_MESSAGE =
        "This source configuration contains an embedded credential. Re-enter it using the auth settings."

    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val sensitiveJsonKeys = setOf(
        "accesstoken",
        "apikey",
        "apisecret",
        "authorization",
        "bearer",
        "credential",
        "credentials",
        "key",
        "password",
        "passwd",
        "secret",
        "secretref",
        "token",
        "xapikey",
        "xauthtoken",
        "proxyauthorization",
    )

    private val embeddedJsonCredentialPattern = Regex(
        "(?i)[\\\"'](?:access[_-]?token|api[_-]?key|apikey|authorization|password|passwd|secret|token)[\\\"']\\s*:\\s*[\\\"'][^\\\"']+[\\\"']",
    )

    data class SecureResult(
        val entity: ScraperConfigEntity,
        val oldSecretReference: String? = null,
    )

    suspend fun secureForPersistence(
        config: ScraperConfigEntity,
        secretStore: ScraperSecretStore,
    ): SecureResult {
        val contract = JsonScraperParser.parse(config.configJson)
            ?: return SecureResult(
                entity = config.copy(
                    configJson = EMPTY_CONFIG_JSON,
                    sourceUrl = SensitiveDataRedactor.retainBackupSafeUrl(config.sourceUrl),
                    status = ScraperStatus.ERROR,
                    errorMessage = MALFORMED_CONFIG_MESSAGE,
                ),
                oldSecretReference = null,
            )

        if (containsEmbeddedCredential(contract)) {
            return SecureResult(
                entity = config.copy(
                    configJson = EMPTY_CONFIG_JSON,
                    sourceUrl = SensitiveDataRedactor.retainBackupSafeUrl(config.sourceUrl),
                    status = ScraperStatus.ERROR,
                    errorMessage = EMBEDDED_CREDENTIAL_MESSAGE,
                ),
                oldSecretReference = credentialReference(config.configJson),
            )
        }

        val auth = contract.auth
        val oldReference = auth?.secretRef?.trim()?.takeIf(String::isNotEmpty)
        val sanitizedAuth: AuthConfig?
        var status = config.status
        var errorMessage = config.errorMessage
        var oldReferenceToRemove: String? = null

        if (auth == null) {
            sanitizedAuth = null
        } else if (auth.type == AuthType.NONE) {
            sanitizedAuth = auth.copy(key = "", secretRef = null)
            oldReferenceToRemove = oldReference
        } else {
            val inlineSecret = auth.key.trim()
            val storedSecret = oldReference?.let { reference -> secretStore.get(reference) }
            when {
                inlineSecret.isNotEmpty() -> {
                    val reference = secretStore.put(inlineSecret, oldReference)
                    sanitizedAuth = auth.copy(key = "", secretRef = reference)
                    oldReferenceToRemove = oldReference?.takeUnless { it == reference }
                    status = ScraperStatus.ACTIVE
                    errorMessage = null
                }
                storedSecret != null -> {
                    sanitizedAuth = auth.copy(key = "", secretRef = oldReference)
                    status = if (status == ScraperStatus.ERROR &&
                        errorMessage == CREDENTIAL_REQUIRED_MESSAGE
                    ) {
                        ScraperStatus.ACTIVE
                    } else {
                        status
                    }
                    errorMessage = if (status == ScraperStatus.ACTIVE) null else errorMessage
                }
                else -> {
                    sanitizedAuth = auth.copy(key = "", secretRef = null)
                    oldReferenceToRemove = oldReference
                    status = ScraperStatus.ERROR
                    errorMessage = CREDENTIAL_REQUIRED_MESSAGE
                }
            }
        }

        return SecureResult(
            entity = config.copy(
                configJson = encodeContract(contract.copy(auth = sanitizedAuth)),
                sourceUrl = SensitiveDataRedactor.retainBackupSafeUrl(config.sourceUrl),
                status = status,
                errorMessage = errorMessage,
            ),
            oldSecretReference = oldReferenceToRemove,
        )
    }

    /** Removes both inline credentials and opaque references before manual backup. */
    fun sanitizeForBackupJson(rawConfigJson: String): String {
        val contract = JsonScraperParser.parse(rawConfigJson) ?: return EMPTY_CONFIG_JSON
        return json.parseToJsonElement(
            encodeContract(contract.copy(auth = contract.auth?.withoutSecret())),
        ).redactSensitiveJson().toString()
    }

    /** Restored authenticated definitions are intentionally unhealthy until a secret is re-entered. */
    fun restoreFromBackup(config: ScraperConfigEntity): ScraperConfigEntity {
        val contract = JsonScraperParser.parse(config.configJson) ?: return config.copy(
            configJson = EMPTY_CONFIG_JSON,
            sourceUrl = SensitiveDataRedactor.retainBackupSafeUrl(config.sourceUrl),
            status = ScraperStatus.ERROR,
            errorMessage = MALFORMED_CONFIG_MESSAGE,
        )
        val hadEmbeddedCredential = containsEmbeddedCredential(contract)
        val sanitized = contract.copy(auth = contract.auth?.withoutSecret())
        val requiresCredential = sanitized.auth?.type?.requiresCredential() == true
        return config.copy(
            configJson = json.parseToJsonElement(encodeContract(sanitized))
                .redactSensitiveJson()
                .toString(),
            sourceUrl = SensitiveDataRedactor.retainSafeUrl(config.sourceUrl),
            status = if (requiresCredential || hadEmbeddedCredential) ScraperStatus.ERROR else config.status,
            errorMessage = when {
                requiresCredential -> RESTORED_CREDENTIAL_MESSAGE
                hadEmbeddedCredential -> EMBEDDED_CREDENTIAL_MESSAGE
                else -> config.errorMessage
            },
        )
    }

    fun credentialReference(rawConfigJson: String): String? =
        JsonScraperParser.parse(rawConfigJson)?.auth?.secretRef
            ?.trim()
            ?.takeIf(String::isNotEmpty)

    fun AuthType.requiresCredential(): Boolean = this != AuthType.NONE

    private fun AuthConfig.withoutSecret(): AuthConfig = copy(key = "", secretRef = null)

    private fun encodeContract(contract: ScraperContract): String =
        json.encodeToString(ScraperContract.serializer(), contract)

    private fun JsonElement.redactSensitiveJson(): JsonElement = when (this) {
        is JsonObject -> JsonObject(
            entries
                .filterNot { (key, _) ->
                    key.lowercase().replace("_", "").replace("-", "") in sensitiveJsonKeys
                }
                .associate { (key, value) -> key to value.redactSensitiveJson() },
        )
        is JsonArray -> JsonArray(map { element -> element.redactSensitiveJson() })
        is JsonPrimitive -> this
    }

    private fun containsEmbeddedCredential(contract: ScraperContract): Boolean {
        if (SensitiveDataRedactor.retainBackupSafeUrl(contract.baseUrl) == null ||
            SensitiveDataRedactor.containsCredentialPattern(contract.baseUrl)
        ) return true

        val endpoints = listOfNotNull(
            contract.endpoints.search,
            contract.endpoints.metadata,
            contract.endpoints.trending,
            contract.endpoints.newReleases,
        )
        return hasSensitiveMap(contract.headers) ||
            endpoints.any { endpoint ->
                SensitiveDataRedactor.containsCredentialPattern(endpoint.path) ||
                    hasSensitiveMap(endpoint.params) ||
                    hasSensitiveMap(endpoint.headers) ||
                    SensitiveDataRedactor.containsCredentialPattern(endpoint.body.orEmpty()) ||
                    embeddedJsonCredentialPattern.containsMatchIn(endpoint.body.orEmpty())
            }
    }

    private fun hasSensitiveMap(values: Map<String, String>): Boolean = values.any { (key, value) ->
        isCredentialMapKey(key) || SensitiveDataRedactor.containsCredentialPattern(value)
    }

    private fun isCredentialMapKey(key: String): Boolean {
        val normalized = key.lowercase().replace("_", "").replace("-", "")
        return normalized == "key" ||
            normalized.contains("authorization") ||
            normalized.contains("apikey") ||
            normalized.contains("authtoken") ||
            normalized.contains("password") ||
            normalized.contains("passwd") ||
            normalized.contains("secret") ||
            normalized.contains("credential") ||
            normalized == "token" ||
            normalized.endsWith("token")
    }

    private const val EMPTY_CONFIG_JSON = "{}"
}
