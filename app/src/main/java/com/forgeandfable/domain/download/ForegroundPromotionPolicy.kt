package com.forgeandfable.domain.download

/** Bounded policy for failures while WorkManager promotes a transfer to the foreground. */
object ForegroundPromotionPolicy {
    const val MAX_PROMOTION_ATTEMPTS = 3

    fun shouldRetry(runAttemptCount: Int): Boolean =
        runAttemptCount in 0 until MAX_PROMOTION_ATTEMPTS
}
