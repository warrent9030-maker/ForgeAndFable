package com.forgeandfable.domain.player

/**
 * Single boundary for phone, Media3, notification, Bluetooth and car starts.
 * Queueing/preparing is intentionally not an authorization event. The injected
 * policy owns the process-local lease; this class never persists one.
 */
internal class SessionPlaybackGate(
    private val authorize: (Long) -> Boolean,
    private val endSession: () -> Unit,
    private val denied: () -> Unit,
) {
    private var selectedItemId: Long? = null

    fun onSelectionChanged(itemId: Long?) {
        if (selectedItemId != itemId) endSession()
        selectedItemId = itemId
    }

    fun requestPlay(itemId: Long?): Boolean {
        onSelectionChanged(itemId)
        if (itemId != null && authorize(itemId)) return true
        denied()
        return false
    }

    fun end() = endSession()
}
