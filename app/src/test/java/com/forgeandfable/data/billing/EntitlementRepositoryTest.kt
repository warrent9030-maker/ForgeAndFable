package com.forgeandfable.data.billing

import com.forgeandfable.domain.billing.ClockReading
import com.forgeandfable.domain.billing.MediaMode
import com.forgeandfable.domain.billing.OwnershipReconciliation
import com.forgeandfable.domain.billing.TrialClock
import com.forgeandfable.domain.billing.TrialPolicy
import com.forgeandfable.domain.billing.TrialStartResult
import com.forgeandfable.domain.billing.TrialStatus
import com.forgeandfable.domain.billing.VerifiedLifetimePurchase
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class EntitlementRepositoryTest {
    private val clock = FakeClock()
    private val store = MemoryStore()
    private fun repository() = EntitlementRepository(store, clock)

    @Test fun `install initialize browse and repeated checkpoints do not start trial`() = runTest {
        val repo = repository()
        assertTrue(repo.state.value.loading)
        repo.initialize()
        repeat(3) { repo.checkpoint() }
        assertEquals(TrialStatus.NOT_STARTED, repo.state.value.trialStatus)
        assertNull(store.record?.trialStartUtcMillis)
        assertFalse(repo.authorizeSession(1, MediaMode.AUDIO))
    }

    @Test fun `concurrent trial taps have one durable start and never extend expiry`() = runTest {
        val repo = repository()
        val results = List(20) { async { repo.startTrial() } }.awaitAll()
        assertEquals(1, results.count { it == TrialStartResult.STARTED })
        val start = store.record!!.trialStartUtcMillis
        val expiry = store.record!!.trialExpiryUtcMillis
        clock.advance(5_000)
        assertEquals(TrialStartResult.ALREADY_STARTED, repo.startTrial())
        assertEquals(start, store.record!!.trialStartUtcMillis)
        assertEquals(expiry, store.record!!.trialExpiryUtcMillis)
    }

    @Test fun `concurrent purchase trial and duplicate callbacks preserve independent state`() = runTest {
        val repo = repository()
        listOf(
            async { repo.startTrial() },
            async { repo.recordVerifiedPurchase(purchase()) },
            async { repo.recordVerifiedPurchase(purchase(acknowledged = true)) },
        ).awaitAll()
        assertEquals(TrialStatus.ACTIVE, repo.state.value.trialStatus)
        assertTrue(repo.state.value.lifetimeOwned)
        assertEquals(1, store.record!!.purchases.size)
        assertTrue(repo.pendingAcknowledgements(ignoreBackoff = true).isEmpty())
    }

    @Test fun `cancelling caller cannot split trial commit from publishing its dates`() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val blockingStore = object : EntitlementStore {
            override suspend fun read() = store.read()
            override suspend fun write(record: EntitlementRecord) {
                entered.complete(Unit)
                release.await()
                store.write(record)
            }
        }
        val repo = EntitlementRepository(blockingStore, clock)
        val activation = launch { repo.startTrial() }
        entered.await()
        activation.cancel()
        release.complete(Unit)
        activation.join()
        assertNotNull(store.record!!.trialStartUtcMillis)
        assertEquals(store.record!!.trialStartUtcMillis, repo.state.value.trialStartUtcMillis)
        assertEquals(TrialStartResult.ALREADY_STARTED, repo.startTrial())
    }

    @Test fun `restart in same boot counts sleep with rolled back wall clock`() = runTest {
        repository().startTrial()
        clock.elapsed += TrialPolicy.DURATION_MILLIS
        clock.wall = 1
        val restarted = repository()
        restarted.initialize()
        assertEquals(TrialStatus.EXPIRED, restarted.state.value.trialStatus)
        assertFalse(restarted.authorizeSession(1, MediaMode.AUDIO))
    }

    @Test fun `trial has exact boundary across synchronous media starts`() = runTest {
        val repo = repository()
        repo.startTrial()
        clock.advance(TrialPolicy.DURATION_MILLIS - 1)
        assertTrue(repo.authorizeSessionNow(1, MediaMode.AUDIO))
        repo.endSession()
        clock.advance(1)
        assertFalse(repo.authorizeSessionNow(1, MediaMode.AUDIO))
        assertEquals(TrialStatus.EXPIRED, repo.state.value.trialStatus)
    }

    @Test fun `existing session continues at expiry but explicit pause terminates`() = runTest {
        val repo = repository()
        repo.startTrial()
        assertTrue(repo.authorizeSession(1, MediaMode.AUDIO))
        clock.advance(TrialPolicy.DURATION_MILLIS)
        assertTrue(repo.authorizeSession(1, MediaMode.AUDIO))
        repo.endSession(1, MediaMode.AUDIO)
        assertFalse(repo.authorizeSession(1, MediaMode.AUDIO))
    }

    @Test fun `a synchronous forward jump remains latched before next persistence`() = runTest {
        val repo = repository()
        repo.startTrial()
        val originalWall = clock.wall
        clock.wall += TrialPolicy.DURATION_MILLIS
        assertFalse(repo.authorizeSessionNow(1, MediaMode.READER))
        clock.wall = originalWall
        repo.checkpoint()
        val restarted = repository()
        restarted.initialize()
        assertEquals(TrialStatus.EXPIRED, restarted.state.value.trialStatus)
    }

    @Test fun `write failure gives no false trial or ownership grant`() = runTest {
        val repo = repository()
        store.failWrites = true
        assertEquals(TrialStartResult.UNAVAILABLE, repo.startTrial())
        assertFalse(repo.state.value.canStartSession)
        assertFalse(repo.recordVerifiedPurchase(purchase()))
        assertFalse(repo.state.value.lifetimeOwned)
        assertTrue(repo.state.value.storeProblem)
        assertNull(store.record)
    }

    @Test fun `uncertain committed activation reloads the original start before retry`() = runTest {
        val repo = repository()
        store.throwAfterCommit = true
        assertEquals(TrialStartResult.UNAVAILABLE, repo.startTrial())
        val committedStart = store.record!!.trialStartUtcMillis
        clock.advance(2_000)
        assertEquals(TrialStartResult.ALREADY_STARTED, repo.startTrial())
        store.throwAfterCommit = false
        repo.retryLoad()
        assertEquals(TrialStartResult.ALREADY_STARTED, repo.startTrial())
        assertEquals(committedStart, store.record!!.trialStartUtcMillis)
    }

    @Test fun `checkpoint after uncertain activation never overwrites its committed start`() = runTest {
        val repo = repository()
        store.throwAfterCommit = true
        assertEquals(TrialStartResult.UNAVAILABLE, repo.startTrial())
        val committedStart = store.record!!.trialStartUtcMillis
        store.throwAfterCommit = false
        clock.advance(2_000)
        repo.checkpoint()
        assertEquals(committedStart, store.record!!.trialStartUtcMillis)
        assertEquals(TrialStatus.ACTIVE, repo.state.value.trialStatus)
    }

    @Test fun `purchase callback after uncertain activation preserves the committed trial`() = runTest {
        val repo = repository()
        store.throwAfterCommit = true
        repo.startTrial()
        val committedStart = store.record!!.trialStartUtcMillis
        store.throwAfterCommit = false
        repo.recordVerifiedPurchase(purchase())
        assertEquals(committedStart, store.record!!.trialStartUtcMillis)
        assertTrue(repo.state.value.lifetimeOwned)
    }

    @Test fun `checkpoint recovers uncertain ownership and acknowledgement commits`() = runTest {
        val repo = repository()
        store.throwAfterCommit = true
        assertFalse(repo.recordVerifiedPurchase(purchase()))
        store.throwAfterCommit = false
        repo.checkpoint()
        assertTrue(repo.state.value.lifetimeOwned)
        assertEquals(1, repo.pendingAcknowledgements(ignoreBackoff = true).size)
        store.throwAfterCommit = true
        assertFalse(repo.markAcknowledged("test-token"))
        store.throwAfterCommit = false
        repo.checkpoint()
        assertTrue(repo.pendingAcknowledgements(ignoreBackoff = true).isEmpty())
        assertTrue(store.record!!.purchases.single().acknowledged)
    }

    @Test fun `uncertain ownership removal is reread before a delayed callback can grant`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        store.throwAfterCommit = true
        assertFalse(repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList())))
        store.throwAfterCommit = false
        assertFalse(repo.recordVerifiedPurchase(purchase()))
        assertFalse(repo.state.value.lifetimeOwned)
        assertTrue(repo.pendingAcknowledgements(ignoreBackoff = true).isEmpty())
    }

    @Test fun `disappearing file in an already initialized process is not a fresh trial`() = runTest {
        val repo = repository()
        repo.startTrial()
        store.record = null
        repo.retryLoad()
        assertEquals(TrialStatus.UNAVAILABLE, repo.state.value.trialStatus)
        assertEquals(TrialStartResult.UNAVAILABLE, repo.startTrial())
        assertNull(store.record)
    }

    @Test fun `corrupt storage is never replaced as fresh trial`() = runTest {
        store.unavailable = true
        val repo = repository()
        repo.initialize()
        assertEquals(TrialStatus.UNAVAILABLE, repo.state.value.trialStatus)
        assertEquals(TrialStartResult.UNAVAILABLE, repo.startTrial())
        assertEquals(0, store.writes)
        repo.checkpoint()
        assertEquals(0, store.writes)
    }

    @Test fun `verified restore recovers lifetime from corruption but does not reset trial`() = runTest {
        store.unavailable = true
        val repo = repository()
        assertTrue(repo.recordVerifiedPurchase(purchase()))
        assertTrue(repo.state.value.lifetimeOwned)
        assertTrue(store.record!!.trialUnavailable)
        assertEquals(TrialStartResult.UNAVAILABLE, repo.startTrial())
        repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList()))
        assertFalse(repo.state.value.lifetimeOwned)
        assertEquals(TrialStatus.UNAVAILABLE, repo.state.value.trialStatus)
        assertEquals(TrialStartResult.UNAVAILABLE, repo.startTrial())
    }

    @Test fun `verified grant persists acknowledgement in same record before Play is called`() = runTest {
        val repo = repository()
        assertTrue(repo.recordVerifiedPurchase(purchase()))
        assertTrue(repo.state.value.lifetimeOwned)
        assertEquals(1, store.writes)
        assertFalse(store.record!!.purchases.single().acknowledged)
        assertEquals("test-token", repo.pendingAcknowledgements().single().purchaseToken)
    }

    @Test fun `duplicate callbacks and queries never downgrade an acknowledged purchase`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        repo.markAcknowledged("test-token")
        repeat(3) { repo.recordVerifiedPurchase(purchase()) }
        repo.reconcileOwnership(OwnershipReconciliation.Complete(listOf(purchase(), purchase())))
        assertEquals(1, store.record!!.purchases.size)
        assertTrue(store.record!!.purchases.single().acknowledged)
        assertTrue(repo.pendingAcknowledgements().isEmpty())
        assertTrue(repo.markAcknowledged("test-token"))
    }

    @Test fun `acknowledgement retry survives process death and observes backoff`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        repo.recordAcknowledgementFailure("test-token")
        val restarted = repository()
        assertTrue(restarted.pendingAcknowledgements().isEmpty())
        assertEquals(1, restarted.pendingAcknowledgements(ignoreBackoff = true).single().failureCount)
        clock.advance(30_000)
        assertEquals(1, restarted.pendingAcknowledgements().size)
        restarted.markAcknowledged("test-token")
        assertTrue(repository().pendingAcknowledgements(ignoreBackoff = true).isEmpty())
    }

    @Test fun `lifetime has no offline expiry and failed reconciliation cannot remove it`() = runTest {
        repository().recordVerifiedPurchase(purchase(acknowledged = true))
        clock.advance(50L * 365 * TrialPolicy.DAY_MILLIS)
        val restarted = repository()
        restarted.initialize()
        assertTrue(restarted.state.value.lifetimeOwned)
        assertFalse(restarted.reconcileOwnership(OwnershipReconciliation.Unreliable))
        assertTrue(restarted.authorizeSession(1, MediaMode.AUDIO))
    }

    @Test fun `only complete successful empty ownership query removes cached ownership`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        assertTrue(repo.authorizeSession(1, MediaMode.AUDIO))
        repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList()))
        assertFalse(repo.state.value.lifetimeOwned)
        assertTrue(repo.authorizeSession(1, MediaMode.AUDIO))
        assertFalse(repo.authorizeSession(2, MediaMode.AUDIO))
    }

    @Test fun `delayed signed callback cannot undo complete ownership removal`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList()))
        assertFalse(repo.recordVerifiedPurchase(purchase()))
        assertFalse(repo.state.value.lifetimeOwned)
        assertEquals(1, store.record!!.retiredPurchaseTokenHashes.size)
        assertFalse(store.record!!.retiredPurchaseTokenHashes.single().contains("test-token"))
        assertTrue(repo.pendingAcknowledgements(ignoreBackoff = true).isEmpty())
    }

    @Test fun `retired token replay stays rejected after process death`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList()))
        val restarted = repository()
        assertFalse(restarted.recordVerifiedPurchase(purchase()))
        assertFalse(restarted.state.value.lifetimeOwned)
    }

    @Test fun `complete verified query can restore a retired token after account changes`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList()))
        assertTrue(repo.reconcileOwnership(OwnershipReconciliation.Complete(listOf(purchase(acknowledged = true)))))
        assertTrue(repo.state.value.lifetimeOwned)
        assertTrue(store.record!!.retiredPurchaseTokenHashes.isEmpty())
        assertTrue(repo.pendingAcknowledgements(ignoreBackoff = true).isEmpty())
    }

    @Test fun `retired token does not block a newly purchased different token`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList()))
        val newPurchase = VerifiedLifetimePurchase("test-lifetime", "com.forgeandfable", "new-test-token", "signed-new-payload", "new-test-signature", false)
        assertTrue(repo.recordVerifiedPurchase(newPurchase))
        assertTrue(repo.state.value.lifetimeOwned)
        assertEquals("new-test-token", repo.pendingAcknowledgements().single().purchaseToken)
    }

    @Test fun `revocation never changes original trial dates and active trial still grants access`() = runTest {
        val repo = repository()
        repo.startTrial()
        val start = repo.state.value.trialStartUtcMillis
        val expiry = repo.state.value.trialExpiryUtcMillis
        repo.recordVerifiedPurchase(purchase())
        repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList()))
        assertEquals(start, repo.state.value.trialStartUtcMillis)
        assertEquals(expiry, repo.state.value.trialExpiryUtcMillis)
        assertEquals(TrialStatus.ACTIVE, repo.state.value.trialStatus)
        assertTrue(repo.state.value.canStartSession)
    }

    @Test fun `failed revocation write preserves last durably owned state`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        store.failWrites = true
        assertFalse(repo.reconcileOwnership(OwnershipReconciliation.Complete(emptyList())))
        assertTrue(repo.state.value.lifetimeOwned)
    }

    @Test fun `failed checkpoint never erases known lifetime`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase(acknowledged = true))
        store.failWrites = true
        repo.checkpoint()
        assertTrue(repo.state.value.storeProblem)
        assertTrue(repo.state.value.lifetimeOwned)
    }

    @Test fun `promo purchase without order identifier follows normal grant path`() = runTest {
        val repo = repository()
        repo.recordVerifiedPurchase(purchase())
        assertNotNull(store.record)
        assertTrue(repo.state.value.lifetimeOwned)
    }

    @Test fun `repository recreates no durable session lease`() = runTest {
        val repo = repository()
        repo.startTrial()
        repo.authorizeSession(1, MediaMode.READER)
        clock.advance(TrialPolicy.DURATION_MILLIS)
        val restarted = repository()
        assertFalse(restarted.authorizeSession(1, MediaMode.READER))
    }

    @Test fun `purchase data never leaks into ordinary model diagnostics`() = runTest {
        val repo = repository()
        val proof = purchase()
        repo.recordVerifiedPurchase(proof)
        val diagnostics = listOf(proof, store.record, store.record!!.purchases.single(), repo.pendingAcknowledgements().single(), repo.state.value).joinToString()
        assertFalse(diagnostics.contains("test-token"))
        assertFalse(diagnostics.contains("signed-payload"))
        assertFalse(diagnostics.contains("test-signature"))
    }

    private fun purchase(acknowledged: Boolean = false) = VerifiedLifetimePurchase(
        productId = "test-lifetime",
        packageName = "com.forgeandfable",
        purchaseToken = "test-token",
        signedData = "signed-payload",
        signature = "test-signature",
        acknowledged = acknowledged,
    )

    private class FakeClock : TrialClock {
        var wall = 1_800_000_000_000L
        var elapsed = 10_000L
        var boot: String? = "boot-a"
        override fun read() = ClockReading(wall, elapsed, boot)
        fun advance(millis: Long) { wall += millis; elapsed += millis }
    }

    private class MemoryStore : EntitlementStore {
        var record: EntitlementRecord? = null
        var failWrites = false
        var throwAfterCommit = false
        var unavailable = false
        var writes = 0
        override suspend fun read(): EntitlementStoreRead = when {
            unavailable -> EntitlementStoreRead.Unavailable
            record == null -> EntitlementStoreRead.Missing
            else -> EntitlementStoreRead.Loaded(record!!)
        }
        override suspend fun write(record: EntitlementRecord) {
            if (failWrites) throw IOException("storage unavailable")
            this.record = record
            unavailable = false
            writes++
            if (throwAfterCommit) throw IOException("uncertain commit")
        }
    }
}
