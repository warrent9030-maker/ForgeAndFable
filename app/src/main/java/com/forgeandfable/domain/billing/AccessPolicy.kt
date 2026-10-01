package com.forgeandfable.domain.billing

enum class TrialStatus { NOT_STARTED, ACTIVE, EXPIRED, UNAVAILABLE }

/** Deliberately contains no token, signed payload, order ID or billing diagnostics. */
data class EntitlementState(
    val loading: Boolean = true,
    val trialStatus: TrialStatus = TrialStatus.NOT_STARTED,
    val trialStartUtcMillis: Long? = null,
    val trialExpiryUtcMillis: Long? = null,
    val effectiveNowUtcMillis: Long = 0,
    val lifetimeOwned: Boolean = false,
    val pendingAcknowledgementCount: Int = 0,
    val storeProblem: Boolean = false,
) {
    val canStartSession: Boolean get() = AccessPolicy.canStartSession(this)
    val remainingTrialDays: Int get() = trialExpiryUtcMillis?.let {
        TrialPolicy.remainingDays(it, effectiveNowUtcMillis)
    } ?: 0
}

object AccessPolicy {
    fun canStartSession(state: EntitlementState): Boolean =
        !state.loading && (state.lifetimeOwned || state.trialStatus == TrialStatus.ACTIVE)
}

enum class TrialStartResult { STARTED, ALREADY_STARTED, UNAVAILABLE }

enum class MediaMode { AUDIO, READER }
