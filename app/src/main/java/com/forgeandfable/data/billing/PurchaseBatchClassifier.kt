package com.forgeandfable.data.billing

import com.forgeandfable.domain.billing.OwnershipReconciliation
import com.forgeandfable.domain.billing.VerifiedLifetimePurchase

enum class ObservedPurchaseState { PURCHASED, PENDING, UNSPECIFIED }

/** Android-free input adapter. Never include raw observations in diagnostics or UI state. */
class PurchaseObservation(
    val productIds: List<String>,
    val state: ObservedPurchaseState,
    val signedData: String,
    val signature: String,
) {
    override fun toString(): String = "PurchaseObservation(redacted)"
}

class ClassifiedPurchaseBatch(
    val verifiedPurchases: List<VerifiedLifetimePurchase>,
    val hasPending: Boolean,
    val hasMatchingPurchase: Boolean,
    val unreliable: Boolean,
) {
    /** A callback, partial query or verification error is never revocation evidence. */
    fun reconciliation(completeQuery: Boolean): OwnershipReconciliation =
        if (completeQuery && !unreliable) OwnershipReconciliation.Complete(verifiedPurchases)
        else OwnershipReconciliation.Unreliable

    override fun toString(): String = "ClassifiedPurchaseBatch(verifiedCount=${verifiedPurchases.size}, pending=$hasPending, unreliable=$unreliable)"
}

/**
 * Version 1 has exactly one INAPP product. Unexpected products are treated conservatively as
 * unreliable query evidence, rather than silently discarded to manufacture an empty result.
 */
class PurchaseBatchClassifier(
    private val expectedProduct: String,
    private val verify: (signedData: String, signature: String) -> VerifiedLifetimePurchase?,
) {
    fun classify(observations: List<PurchaseObservation>): ClassifiedPurchaseBatch {
        val verified = mutableListOf<VerifiedLifetimePurchase>()
        var pending = false
        var matching = false
        var unreliable = false
        observations.forEach { observed ->
            if (expectedProduct !in observed.productIds) {
                unreliable = true
                return@forEach
            }
            matching = true
            // Multi-product bundles are not a supported release offer either.
            if (observed.productIds.any { it != expectedProduct }) unreliable = true
            when (observed.state) {
                ObservedPurchaseState.PENDING -> pending = true
                ObservedPurchaseState.UNSPECIFIED -> unreliable = true
                ObservedPurchaseState.PURCHASED -> {
                    val proof = try { verify(observed.signedData, observed.signature) } catch (_: Exception) { null }
                    if (proof == null || proof.productId != expectedProduct) unreliable = true
                    else verified += proof
                }
            }
        }
        return ClassifiedPurchaseBatch(verified.toList(), pending, matching, unreliable)
    }
}
