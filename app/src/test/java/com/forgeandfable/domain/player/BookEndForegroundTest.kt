package com.forgeandfable.domain.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WAR-57: the service keeps its foreground through a book's end so Up next can start the next one. */
class BookEndForegroundTest {
    @Test
    fun `a book that ends holds the foreground once`() {
        assertTrue(BookEndForeground.shouldHold(ended = true, itemId = 7L, heldItemId = null))
        assertFalse(BookEndForeground.shouldHold(ended = true, itemId = 7L, heldItemId = 7L))
    }

    @Test
    fun `the next book ending holds again`() {
        assertTrue(BookEndForeground.shouldHold(ended = true, itemId = 8L, heldItemId = 7L))
    }

    @Test
    fun `nothing is held while playing, paused or empty`() {
        assertFalse(BookEndForeground.shouldHold(ended = false, itemId = 7L, heldItemId = null))
        assertFalse(BookEndForeground.shouldHold(ended = true, itemId = null, heldItemId = null))
    }

    @Test
    fun `up next gets time to speak up, within its countdown`() {
        assertTrue(BookEndForeground.DECIDE_MS in 500L..UpNextPolicy.COUNTDOWN_SECONDS * 1_000L)
    }
}
