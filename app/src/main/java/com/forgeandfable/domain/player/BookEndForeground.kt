package com.forgeandfable.domain.player

/**
 * When [PlaybackService] holds on to the foreground as a book ends, so Up
 * next can start the following book from the background (WAR-57).
 */
internal object BookEndForeground {
    /** How long to wait for Up next to say whether it is moving on. */
    const val DECIDE_MS = 2_000L

    /** Once per ended book; a book that ends again after replaying holds again. */
    fun shouldHold(ended: Boolean, itemId: Long?, heldItemId: Long?): Boolean =
        ended && itemId != null && itemId != heldItemId
}
