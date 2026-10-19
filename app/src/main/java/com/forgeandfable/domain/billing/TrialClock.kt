package com.forgeandfable.domain.billing

import kotlinx.serialization.Serializable

/** Wall time is UTC; elapsed time includes sleep. A null boot ID never proves the same boot. */
fun interface TrialClock {
    fun read(): ClockReading
}

data class ClockReading(
    val utcMillis: Long,
    val elapsedRealtimeMillis: Long,
    val bootId: String?,
)

@Serializable
data class TrialClockAnchor(
    val effectiveUtcMillis: Long,
    val elapsedRealtimeMillis: Long,
    val bootId: String?,
)

object EffectiveTrialClock {
    fun advance(previous: TrialClockAnchor?, reading: ClockReading): TrialClockAnchor {
        val wall = reading.utcMillis.coerceAtLeast(0L)
        val elapsed = reading.elapsedRealtimeMillis.coerceAtLeast(0L)
        val identifiedBoot = reading.bootId?.takeIf(String::isNotBlank)
        var effective = maxOf(wall, previous?.effectiveUtcMillis ?: 0L)
        if (previous != null && identifiedBoot != null && identifiedBoot == previous.bootId &&
            elapsed >= previous.elapsedRealtimeMillis
        ) {
            effective = maxOf(effective, saturatedAdd(previous.effectiveUtcMillis, elapsed - previous.elapsedRealtimeMillis))
        }
        return TrialClockAnchor(effective, elapsed, identifiedBoot)
    }

    internal fun saturatedAdd(left: Long, right: Long): Long =
        if (right > Long.MAX_VALUE - left) Long.MAX_VALUE else left + right
}

object TrialPolicy {
    const val DAY_MILLIS = 24L * 60 * 60 * 1_000
    const val DURATION_MILLIS = 30L * DAY_MILLIS

    fun expiry(startUtcMillis: Long): Long = EffectiveTrialClock.saturatedAdd(startUtcMillis, DURATION_MILLIS)

    fun isActive(expiryUtcMillis: Long, effectiveNowUtcMillis: Long): Boolean = effectiveNowUtcMillis < expiryUtcMillis

    fun remainingDays(expiryUtcMillis: Long, effectiveNowUtcMillis: Long): Int {
        if (!isActive(expiryUtcMillis, effectiveNowUtcMillis)) return 0
        val remaining = expiryUtcMillis - effectiveNowUtcMillis
        return ((remaining - 1L) / DAY_MILLIS + 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
