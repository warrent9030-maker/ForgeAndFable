package com.forgeandfable.data.billing

import com.forgeandfable.domain.billing.OwnershipReconciliation
import com.forgeandfable.domain.billing.VerifiedLifetimePurchase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PurchaseBatchClassifierTest {
    private val verifierCalls = mutableListOf<Pair<String, String>>()
    private val classifier = PurchaseBatchClassifier(PRODUCT) { data, signature ->
        verifierCalls += data to signature
        if (signature == "valid-signature") proof(data) else null
    }

    @Test fun `only a complete successful empty batch can remove ownership`() {
        val result = classifier.classify(emptyList())
        assertFalse(result.unreliable)
        assertTrue(result.reconciliation(completeQuery = true) is OwnershipReconciliation.Complete)
        assertEquals(OwnershipReconciliation.Unreliable, result.reconciliation(completeQuery = false))
    }

    @Test fun `verified callback grants eligible proof without becoming revocation evidence`() {
        val result = classifier.classify(listOf(observation()))
        assertFalse(result.unreliable)
        assertEquals(1, result.verifiedPurchases.size)
        assertTrue(result.hasMatchingPurchase)
        assertFalse(result.hasPending)
        assertEquals(OwnershipReconciliation.Unreliable, result.reconciliation(completeQuery = false))
    }

    @Test fun `wrong product cannot be silently discarded into an empty authoritative query`() {
        val result = classifier.classify(listOf(observation(products = listOf("other-product"))))
        assertTrue(result.unreliable)
        assertFalse(result.hasMatchingPurchase)
        assertTrue(result.verifiedPurchases.isEmpty())
        assertEquals(OwnershipReconciliation.Unreliable, result.reconciliation(completeQuery = true))
    }

    @Test fun `missing product and unsupported bundles are unreliable`() {
        for (products in listOf(emptyList(), listOf(PRODUCT, "other"))) {
            assertTrue(classifier.classify(listOf(observation(products = products))).unreliable)
        }
    }

    @Test fun `pending never calls verifier and never grants lifetime`() {
        val result = classifier.classify(listOf(observation(state = ObservedPurchaseState.PENDING)))
        assertTrue(result.hasPending)
        assertTrue(result.hasMatchingPurchase)
        assertTrue(result.verifiedPurchases.isEmpty())
        assertTrue(verifierCalls.isEmpty())
    }

    @Test fun `pending to purchased clears pending in replacement callback batch`() {
        assertTrue(classifier.classify(listOf(observation(state = ObservedPurchaseState.PENDING))).hasPending)
        val purchased = classifier.classify(listOf(observation()))
        assertFalse(purchased.hasPending)
        assertEquals(1, purchased.verifiedPurchases.size)
    }

    @Test fun `unknown purchase state is unreliable and does not grant`() {
        val result = classifier.classify(listOf(observation(state = ObservedPurchaseState.UNSPECIFIED)))
        assertTrue(result.unreliable)
        assertTrue(result.verifiedPurchases.isEmpty())
        assertTrue(verifierCalls.isEmpty())
    }

    @Test fun `invalid signature cannot revoke cached ownership`() {
        val result = classifier.classify(listOf(observation(signature = "invalid")))
        assertTrue(result.unreliable)
        assertTrue(result.verifiedPurchases.isEmpty())
        assertEquals(OwnershipReconciliation.Unreliable, result.reconciliation(completeQuery = true))
    }

    @Test fun `bad payload does not discard independently verified lifetime proof`() {
        val result = classifier.classify(listOf(observation(), observation(signature = "invalid")))
        assertTrue(result.unreliable)
        assertEquals(1, result.verifiedPurchases.size)
        assertEquals(OwnershipReconciliation.Unreliable, result.reconciliation(completeQuery = true))
    }

    @Test fun `verification receives exact original payload and signature`() {
        classifier.classify(listOf(observation(data = " exact payload\n ")))
        assertEquals(listOf(" exact payload\n " to "valid-signature"), verifierCalls)
    }

    @Test fun `verification exceptions are contained and fail closed`() {
        val throwing = PurchaseBatchClassifier(PRODUCT) { _, _ -> error("synthetic verifier failure") }
        assertTrue(throwing.classify(listOf(observation())).unreliable)
    }

    @Test fun `classifier independently rejects a proof for another product`() {
        val incorrect = PurchaseBatchClassifier(PRODUCT) { _, _ ->
            VerifiedLifetimePurchase("other", "com.forgeandfable", "synthetic-token", "synthetic-data", "synthetic-signature", false)
        }
        val result = incorrect.classify(listOf(observation()))
        assertTrue(result.unreliable)
        assertTrue(result.verifiedPurchases.isEmpty())
    }

    @Test fun `ordinary diagnostics contain no original signed content`() {
        val observation = observation(data = "sensitive-original-content", signature = "sensitive-signature")
        val result = classifier.classify(listOf(observation))
        assertFalse("$observation $result".contains("sensitive-original-content"))
        assertFalse("$observation $result".contains("sensitive-signature"))
    }

    private fun observation(
        products: List<String> = listOf(PRODUCT),
        state: ObservedPurchaseState = ObservedPurchaseState.PURCHASED,
        data: String = "synthetic-payload",
        signature: String = "valid-signature",
    ) = PurchaseObservation(products, state, data, signature)

    private fun proof(data: String) = VerifiedLifetimePurchase(PRODUCT, "com.forgeandfable", "synthetic-token", data, "valid-signature", false)

    companion object { private const val PRODUCT = "lifetime_unlock" }
}
