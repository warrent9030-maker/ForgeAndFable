package com.forgeandfable.domain.billing

/**
 * The Play verifier creates this only after product/package/state/token and signature validation.
 * Signed data must be the exact bytes Play signed. Promo purchases do not need an order ID.
 * Never expose instances to UI state or diagnostic output.
 */
class VerifiedLifetimePurchase(
    val productId: String,
    val packageName: String,
    val purchaseToken: String,
    val signedData: String,
    val signature: String,
    val acknowledged: Boolean,
) {
    init {
        require(productId.isNotBlank() && packageName.isNotBlank() && purchaseToken.isNotBlank())
        require(signedData.isNotBlank() && signature.isNotBlank())
    }

    override fun toString(): String = "VerifiedLifetimePurchase(redacted)"
}

sealed interface OwnershipReconciliation {
    /** Only a successful, complete INAPP query with no verification errors may create this. */
    data class Complete(val purchases: List<VerifiedLifetimePurchase>) : OwnershipReconciliation

    /** Failed, unsupported, disconnected, partial or verification-error queries cannot revoke. */
    data object Unreliable : OwnershipReconciliation
}

class PendingAcknowledgement(
    val purchaseToken: String,
    val failureCount: Int,
    val retryAfterUtcMillis: Long,
) {
    override fun toString(): String = "PendingAcknowledgement(redacted)"
}

object AcknowledgementRetryPolicy {
    const val INITIAL_DELAY_MILLIS = 30_000L
    const val MAX_DELAY_MILLIS = 6L * 60 * 60 * 1_000

    fun delayMillis(failureCount: Int): Long =
        (INITIAL_DELAY_MILLIS * (1L shl (failureCount.coerceIn(1, 11) - 1))).coerceAtMost(MAX_DELAY_MILLIS)
}
