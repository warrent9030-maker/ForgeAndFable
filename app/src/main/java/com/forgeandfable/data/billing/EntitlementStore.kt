package com.forgeandfable.data.billing

import com.forgeandfable.domain.billing.TrialClockAnchor
import com.forgeandfable.domain.billing.TrialPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

interface EntitlementStore {
    suspend fun read(): EntitlementStoreRead

    /** Returns only after the entire versioned envelope has been durably, atomically replaced. */
    suspend fun write(record: EntitlementRecord)
}

sealed interface EntitlementStoreRead {
    data object Missing : EntitlementStoreRead
    data object Unavailable : EntitlementStoreRead
    data class Loaded(val record: EntitlementRecord) : EntitlementStoreRead
}

@Serializable
data class EntitlementRecord(
    val version: Int = CURRENT_VERSION,
    val trialStartUtcMillis: Long? = null,
    val trialExpiryUtcMillis: Long? = null,
    /** Recovery from unreadable storage must never manufacture a new trial. */
    val trialUnavailable: Boolean = false,
    val clockAnchor: TrialClockAnchor? = null,
    val purchases: List<StoredLifetimePurchase> = emptyList(),
    /** Prevent delayed callbacks from resurrecting tokens removed by a complete Play query. */
    val retiredPurchaseTokenHashes: List<String> = emptyList(),
) {
    fun isValid(): Boolean = version == CURRENT_VERSION &&
        ((trialStartUtcMillis == null && trialExpiryUtcMillis == null) ||
            (trialStartUtcMillis != null && trialStartUtcMillis >= 0 &&
                trialExpiryUtcMillis == TrialPolicy.expiry(trialStartUtcMillis))) &&
        (clockAnchor == null || (clockAnchor.effectiveUtcMillis >= 0 && clockAnchor.elapsedRealtimeMillis >= 0)) &&
        (trialStartUtcMillis == null || (clockAnchor != null && clockAnchor.effectiveUtcMillis >= trialStartUtcMillis)) &&
        purchases.all(StoredLifetimePurchase::isValid) &&
        purchases.map(StoredLifetimePurchase::purchaseToken).distinct().size == purchases.size &&
        retiredPurchaseTokenHashes.all { it.length == 64 && it.all { character -> character in '0'..'9' || character in 'a'..'f' } } &&
        retiredPurchaseTokenHashes.distinct().size == retiredPurchaseTokenHashes.size

    override fun toString(): String = "EntitlementRecord(version=$version, purchaseCount=${purchases.size}, redacted)"

    companion object { const val CURRENT_VERSION = 1 }
}

@Serializable
data class StoredLifetimePurchase(
    val productId: String,
    val packageName: String,
    val purchaseToken: String,
    val signedData: String,
    val signature: String,
    val acknowledged: Boolean,
    val acknowledgementFailureCount: Int = 0,
    val retryAfterUtcMillis: Long = 0,
) {
    fun isValid(): Boolean = productId.isNotBlank() && packageName.isNotBlank() &&
        purchaseToken.isNotBlank() && signedData.isNotBlank() && signature.isNotBlank() &&
        acknowledgementFailureCount >= 0 && retryAfterUtcMillis >= 0

    override fun toString(): String = "StoredLifetimePurchase(redacted)"
}

/** Cipher injection permits deterministic storage tests without Android or a real purchase. */
interface EntitlementCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
}

/**
 * Dedicated private storage, unrelated to Room or library import/export. The temp file and final
 * file must be in the same private directory. There is deliberately no non-atomic fallback.
 */
class FileEntitlementStore(
    private val file: File,
    private val cipher: EntitlementCipher,
) : EntitlementStore {
    private val json = Json { encodeDefaults = true }

    override suspend fun read(): EntitlementStoreRead = withContext(Dispatchers.IO) {
        try {
            // A leftover first-write file is ambiguous: never interpret it as an unused trial.
            if (!file.exists()) {
                return@withContext if (temporaryFile.exists()) EntitlementStoreRead.Unavailable else EntitlementStoreRead.Missing
            }
            if (file.length() !in 1..MAX_ENVELOPE_BYTES) return@withContext EntitlementStoreRead.Unavailable
            val plaintext = cipher.decrypt(file.readBytes())
            try {
                val record = json.decodeFromString<EntitlementRecord>(plaintext.toString(Charsets.UTF_8))
                if (record.isValid()) EntitlementStoreRead.Loaded(record) else EntitlementStoreRead.Unavailable
            } finally {
                plaintext.fill(0)
            }
        } catch (_: Exception) {
            // Do not log errors: providers may include purchase payloads in exception messages.
            EntitlementStoreRead.Unavailable
        }
    }

    override suspend fun write(record: EntitlementRecord) = withContext(Dispatchers.IO) {
        require(record.isValid()) { "Invalid entitlement record" }
        val parent = checkNotNull(file.parentFile)
        check(parent.isDirectory || parent.mkdirs()) { "Private entitlement directory unavailable" }
        val plaintext = json.encodeToString(record).toByteArray(Charsets.UTF_8)
        val encrypted = try { cipher.encrypt(plaintext) } finally { plaintext.fill(0) }
        check(encrypted.size.toLong() <= MAX_ENVELOPE_BYTES) { "Entitlement envelope too large" }
        // Leave an interrupted temp file as a fail-closed marker until a verified restore succeeds.
        FileOutputStream(temporaryFile).use { output ->
            output.write(encrypted)
            output.fd.sync()
        }
        Files.move(temporaryFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        Unit
    }

    private val temporaryFile get() = File(file.parentFile, "${file.name}.new")

    companion object {
        const val DIRECTORY_NAME = "billing"
        const val FILE_NAME = "entitlements.v1.enc"
        private const val MAX_ENVELOPE_BYTES = 1_048_576L
    }
}
