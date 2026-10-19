package com.forgeandfable.domain.billing

/**
 * Process-local only. Authorize at actual play/open, never during queueing or preparation.
 * Call end for explicit pause/stop, sleep timer, book end, reader exit and service destruction.
 * Do not end for audio focus loss/recovery, rotation, screen lock, or reader backgrounding.
 */
class SessionLeaseController {
    private var lease: SessionLease? = null

    @Synchronized
    fun authorize(itemId: Long, mode: MediaMode, access: EntitlementState, owner: Any? = null): Boolean {
        val requested = SessionLease(itemId, mode, owner)
        if (lease?.matches(itemId, mode, owner) == true) return true
        // Switching books or media modes ends the previous lease even when the new start is denied.
        lease = null
        if (!AccessPolicy.canStartSession(access)) return false
        lease = requested
        return true
    }

    @Synchronized
    fun end(itemId: Long? = null, mode: MediaMode? = null, owner: Any? = null) {
        val current = lease ?: return
        if ((itemId == null || itemId == current.itemId) && (mode == null || mode == current.mode) &&
            (owner == null || owner === current.owner)
        ) lease = null
    }

    @Synchronized
    fun hasLease(itemId: Long, mode: MediaMode, owner: Any? = null): Boolean = lease?.matches(itemId, mode, owner) == true

    /** An opaque reader-navigation-entry identity, never serialized or tied to an Activity. */
    private class SessionLease(val itemId: Long, val mode: MediaMode, val owner: Any?) {
        fun matches(itemId: Long, mode: MediaMode, owner: Any?): Boolean =
            this.itemId == itemId && this.mode == mode && this.owner === owner
    }
}
