package com.forgeandfable.domain.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/** Live transfer measurements. Durable status and retained files remain in Room. */
object DownloadActivityStore {
    val allowMobileData = MutableStateFlow(false)
    private val mutable = MutableStateFlow<Map<Long, DownloadActivity>>(emptyMap())
    val activities = mutable.asStateFlow()
    fun put(id: Long, activity: DownloadActivity) { mutable.update { it + (id to activity) } }
    fun remove(id: Long) { mutable.update { it - id } }
}

data class DownloadActivity(
    val bytes: Long,
    val total: Long?,
    val speed: Long,
    val updatedAtMs: Long,
    val part: Int = 1,
    val parts: Int = 1,
    val finalizing: Boolean = false,
    val restarting: Boolean = false,
) {
    fun label(nowMs: Long): String {
        val prefix = if (parts > 1) "Part $part of $parts · " else ""
        if (finalizing) return prefix + "Finishing download…"
        if (restarting) return prefix + "Connection interrupted · restarting this file"
        val age = (nowMs - updatedAtMs).coerceAtLeast(0L)
        if (age >= 10_000L) return prefix + "Waiting for data · ${formatBytes(bytes)} received"
        val amount = if (total != null && total > 0L) "${formatBytes(bytes)} / ${formatBytes(total)}" else "${formatBytes(bytes)} received"
        if (speed <= 0L || age >= 5_000L) return prefix + amount
        val eta = if (total != null && total > bytes) {
            val seconds = (total - bytes) / speed
            " · about ${if (seconds >= 60) "${(seconds + 59) / 60} min" else "$seconds sec"} left"
        } else ""
        return prefix + amount + " · ${formatBytes(speed)}/s" + eta
    }
}

internal fun downloadElapsedTimeMs(): Long = System.nanoTime() / 1_000_000L
internal fun formatBytes(bytes: Long): String {
    var value = bytes.coerceAtLeast(0L).toDouble()
    val units = listOf("B", "KB", "MB", "GB")
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    return String.format(Locale.US, "%.1f %s", value, units[unit])
}
