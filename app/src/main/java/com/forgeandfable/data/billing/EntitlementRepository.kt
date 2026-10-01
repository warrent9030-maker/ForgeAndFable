package com.forgeandfable.data.billing

import com.forgeandfable.domain.billing.AcknowledgementRetryPolicy
import com.forgeandfable.domain.billing.EffectiveTrialClock
import com.forgeandfable.domain.billing.EntitlementState
import com.forgeandfable.domain.billing.MediaMode
import com.forgeandfable.domain.billing.OwnershipReconciliation
import com.forgeandfable.domain.billing.PendingAcknowledgement
import com.forgeandfable.domain.billing.SessionLeaseController
import com.forgeandfable.domain.billing.TrialClock
import com.forgeandfable.domain.billing.TrialClockAnchor
import com.forgeandfable.domain.billing.TrialPolicy
import com.forgeandfable.domain.billing.TrialStartResult
import com.forgeandfable.domain.billing.TrialStatus
import com.forgeandfable.domain.billing.VerifiedLifetimePurchase
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * All durable mutations are serialized. An uncommitted purchase or trial is never published.
 * Billing UI state belongs to the gateway; pending/cancelled purchases cannot replace access.
 */
@Singleton
class EntitlementRepository @Inject constructor(
    private val store: EntitlementStore,
    private val clock: TrialClock,
) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(EntitlementState())
    val state: StateFlow<EntitlementState> = mutableState.asStateFlow()
    private val clockHead = AtomicReference<TrialClockAnchor?>(null)
    private val sessions = SessionLeaseController()
    private var loaded = false
    private var hasSeenDurableRecord = false
    private var record: EntitlementRecord? = null
    private var storeProblem = false

    suspend fun initialize(): EntitlementState = transaction {
        ensureLoaded()
        mutableState.value
    }

    /** A deliberate retry can recover a temporary storage failure without resetting trial dates. */
    suspend fun retryLoad(): EntitlementState = transaction {
        loaded = false
        ensureLoaded()
        mutableState.value
    }

    /** Invoke at foreground/background, access checks, and a throttled foreground checkpoint. */
    suspend fun checkpoint(): EntitlementState = transaction {
        ensureLoaded()
        record?.let { current -> persist(current.copy(clockAnchor = advanceClock())) }
        mutableState.value
    }

    suspend fun startTrial(): TrialStartResult = transaction {
        ensureLoaded()
        val current = record
        when {
            current == null || current.trialUnavailable || storeProblem -> TrialStartResult.UNAVAILABLE
            current.trialStartUtcMillis != null -> TrialStartResult.ALREADY_STARTED
            else -> {
                val anchor = advanceClock()
                if (persist(current.copy(
                        trialStartUtcMillis = anchor.effectiveUtcMillis,
                        trialExpiryUtcMillis = TrialPolicy.expiry(anchor.effectiveUtcMillis),
                        clockAnchor = anchor,
                    ))
                ) TrialStartResult.STARTED else TrialStartResult.UNAVAILABLE
            }
        }
    }

    suspend fun authorizeSession(itemId: Long, mode: MediaMode, owner: Any? = null): Boolean {
        checkpoint()
        return authorizeSessionNow(itemId, mode, owner)
    }

    /**
     * Media3's synchronous play boundary uses durable access already loaded into memory, with a
     * fresh clock sample. The caller schedules checkpoint() after this check. Loading fails closed.
     * Atomic clockHead latches forward jumps even if wall time is corrected before that checkpoint.
     */
    fun authorizeSessionNow(itemId: Long, mode: MediaMode, owner: Any? = null): Boolean {
        if (!mutableState.value.loading) {
            val now = advanceClock().effectiveUtcMillis
            mutableState.update { access -> access.withEffectiveTime(now) }
        }
        return sessions.authorize(itemId, mode, mutableState.value, owner)
    }

    fun endSession(itemId: Long? = null, mode: MediaMode? = null, owner: Any? = null) = sessions.end(itemId, mode, owner)

    fun hasSession(itemId: Long, mode: MediaMode, owner: Any? = null): Boolean = sessions.hasLease(itemId, mode, owner)

    /** Grant and acknowledgement obligation are one atomic write, before any Play ack call. */
    suspend fun recordVerifiedPurchase(purchase: VerifiedLifetimePurchase): Boolean = transaction {
        ensureLoaded()
        val current = recoverableRecord()
        // A signature proves the original purchase, not current ownership. An old callback cannot
        // override a newer complete query; a complete verified query can restore this token below.
        if (tokenHash(purchase.purchaseToken) in current.retiredPurchaseTokenHashes) return@transaction false
        val existing = current.purchases.firstOrNull { it.purchaseToken == purchase.purchaseToken }
        val merged = purchase.toStored(existing)
        persist(current.copy(
            clockAnchor = advanceClock(),
            purchases = current.purchases.filterNot { it.purchaseToken == purchase.purchaseToken } + merged,
        ))
    }

    /** This is the only code path that may remove lifetime ownership. */
    suspend fun reconcileOwnership(result: OwnershipReconciliation): Boolean = transaction {
        ensureLoaded()
        if (result !is OwnershipReconciliation.Complete) return@transaction false
        val current = recoverableRecord()
        val previous = current.purchases.associateBy { it.purchaseToken }
        val reconciled = result.purchases.groupBy { it.purchaseToken }.values.map { duplicates ->
            val purchase = duplicates.last()
            purchase.toStored(previous[purchase.purchaseToken]).let { stored ->
                if (duplicates.any { it.acknowledged }) stored.copy(acknowledged = true) else stored
            }
        }
        val currentHashes = reconciled.map { tokenHash(it.purchaseToken) }.toSet()
        val removedHashes = current.purchases.filterNot { tokenHash(it.purchaseToken) in currentHashes }
            .map { tokenHash(it.purchaseToken) }
        persist(current.copy(
            clockAnchor = advanceClock(),
            purchases = reconciled,
            retiredPurchaseTokenHashes = (current.retiredPurchaseTokenHashes + removedHashes)
                .filterNot { it in currentHashes }.distinct().sorted(),
        ))
    }

    suspend fun pendingAcknowledgements(ignoreBackoff: Boolean = false): List<PendingAcknowledgement> = transaction {
        ensureLoaded()
        val now = advanceClock().effectiveUtcMillis
        record?.purchases.orEmpty()
            .filter { !it.acknowledged && (ignoreBackoff || it.retryAfterUtcMillis <= now) }
            .map { PendingAcknowledgement(it.purchaseToken, it.acknowledgementFailureCount, it.retryAfterUtcMillis) }
    }

    suspend fun markAcknowledged(purchaseToken: String): Boolean = transaction {
        ensureLoaded()
        val current = record ?: return@transaction false
        val purchase = current.purchases.firstOrNull { it.purchaseToken == purchaseToken } ?: return@transaction false
        if (purchase.acknowledged) return@transaction true
        persist(current.copy(
            clockAnchor = advanceClock(),
            purchases = current.purchases.map {
                if (it.purchaseToken == purchaseToken) it.copy(acknowledged = true, acknowledgementFailureCount = 0, retryAfterUtcMillis = 0) else it
            },
        ))
    }

    suspend fun recordAcknowledgementFailure(purchaseToken: String): Boolean = transaction {
        ensureLoaded()
        val current = record ?: return@transaction false
        val purchase = current.purchases.firstOrNull { it.purchaseToken == purchaseToken } ?: return@transaction false
        if (purchase.acknowledged) return@transaction true
        val anchor = advanceClock()
        val failures = (purchase.acknowledgementFailureCount.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val retryAt = EffectiveTrialClock.saturatedAdd(anchor.effectiveUtcMillis, AcknowledgementRetryPolicy.delayMillis(failures))
        persist(current.copy(
            clockAnchor = anchor,
            purchases = current.purchases.map {
                if (it.purchaseToken == purchaseToken) it.copy(acknowledgementFailureCount = failures, retryAfterUtcMillis = retryAt) else it
            },
        ))
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        val stored = try { store.read() } catch (_: Exception) { EntitlementStoreRead.Unavailable }
        when (stored) {
            EntitlementStoreRead.Missing -> {
                // A file disappearing during this process is not a fresh installation.
                record = if (hasSeenDurableRecord) null else EntitlementRecord()
                storeProblem = hasSeenDurableRecord
            }
            EntitlementStoreRead.Unavailable -> { record = null; storeProblem = true }
            is EntitlementStoreRead.Loaded -> {
                record = stored.record.takeIf(EntitlementRecord::isValid)
                storeProblem = record == null
                if (record != null) hasSeenDurableRecord = true
            }
        }
        loaded = true
        record?.clockAnchor?.let(::mergePersistedClock)
        publish()
    }

    private fun recoverableRecord(): EntitlementRecord = record ?: EntitlementRecord(trialUnavailable = true)

    private suspend fun persist(next: EntitlementRecord): Boolean = try {
        store.write(next)
        record = next
        hasSeenDurableRecord = true
        storeProblem = false
        publish()
        true
    } catch (_: Exception) {
        // Do not publish any uncommitted grant. Retain existing verified ownership and clock head.
        // A failing write can have committed before reporting failure. Never overwrite its outcome
        // using our stale snapshot: every subsequent transaction must read the atomic file first.
        loaded = false
        storeProblem = true
        publish()
        false
    }

    private fun publish() {
        val current = record
        val now = advanceClock().effectiveUtcMillis
        val expiry = current?.trialExpiryUtcMillis
        mutableState.value = EntitlementState(
            loading = false,
            trialStatus = when {
                current == null || current.trialUnavailable -> TrialStatus.UNAVAILABLE
                expiry == null -> TrialStatus.NOT_STARTED
                TrialPolicy.isActive(expiry, now) -> TrialStatus.ACTIVE
                else -> TrialStatus.EXPIRED
            },
            trialStartUtcMillis = current?.trialStartUtcMillis,
            trialExpiryUtcMillis = expiry,
            effectiveNowUtcMillis = now,
            lifetimeOwned = current?.purchases?.isNotEmpty() == true,
            pendingAcknowledgementCount = current?.purchases?.count { !it.acknowledged } ?: 0,
            storeProblem = storeProblem,
        )
    }

    private fun advanceClock(): TrialClockAnchor {
        while (true) {
            val previous = clockHead.get()
            val next = EffectiveTrialClock.advance(previous, clock.read())
            if (clockHead.compareAndSet(previous, next)) return next
        }
    }

    private fun mergePersistedClock(persisted: TrialClockAnchor) {
        while (true) {
            val previous = clockHead.get()
            val candidate = EffectiveTrialClock.advance(persisted, clock.read())
            val next = if (previous != null && previous.effectiveUtcMillis > candidate.effectiveUtcMillis) {
                candidate.copy(effectiveUtcMillis = previous.effectiveUtcMillis)
            } else candidate
            if (clockHead.compareAndSet(previous, next)) return
        }
    }

    private fun EntitlementState.withEffectiveTime(now: Long): EntitlementState = copy(
        effectiveNowUtcMillis = maxOf(now, effectiveNowUtcMillis),
        trialStatus = if (trialStatus == TrialStatus.ACTIVE && trialExpiryUtcMillis != null && now >= trialExpiryUtcMillis) {
            TrialStatus.EXPIRED
        } else trialStatus,
    )

    private fun VerifiedLifetimePurchase.toStored(previous: StoredLifetimePurchase?) = StoredLifetimePurchase(
        productId = productId,
        packageName = packageName,
        purchaseToken = purchaseToken,
        signedData = signedData,
        signature = signature,
        acknowledged = acknowledged || previous?.acknowledged == true,
        acknowledgementFailureCount = previous?.acknowledgementFailureCount ?: 0,
        retryAfterUtcMillis = previous?.retryAfterUtcMillis ?: 0,
    )

    private fun tokenHash(token: String): String {
        val alphabet = "0123456789abcdef"
        return buildString(64) {
            MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)).forEach { byte ->
                val value = byte.toInt() and 0xff
                append(alphabet[value ushr 4])
                append(alphabet[value and 0x0f])
            }
        }
    }

    private suspend fun <T> transaction(action: suspend () -> T): T = mutex.withLock {
        // Cancellation must not split a committed write from the corresponding in-memory publish.
        withContext(NonCancellable) { action() }
    }
}
