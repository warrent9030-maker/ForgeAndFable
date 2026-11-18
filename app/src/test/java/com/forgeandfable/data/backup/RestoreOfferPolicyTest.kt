package com.forgeandfable.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The decision behind the card on an empty shelf: a restore is offered only
 * when the library is empty, a backup exists to restore, and this device has
 * not already said no.
 */
class RestoreOfferPolicyTest {

    private val now = 1_763_000_000_000L
    private val snapshot = SnapshotSummary(exportedAt = now, libraryItemCount = 12)

    @Test
    fun `the offer appears for an empty shelf holding a backup`() {
        assertEquals(RestoreOffer.OFFER, RestoreOfferPolicy.decide(0, snapshot, dismissed = false))
        assertTrue(RestoreOfferPolicy.shouldOffer(0, snapshot, dismissed = false))
    }

    @Test
    fun `a library with books is never asked to restore over itself`() {
        assertEquals(RestoreOffer.LIBRARY_NOT_EMPTY, RestoreOfferPolicy.decide(3, snapshot, dismissed = false))
        assertFalse(RestoreOfferPolicy.shouldOffer(3, snapshot, dismissed = false))
    }

    @Test
    fun `an empty shelf with no snapshot is not offered one`() {
        assertEquals(RestoreOffer.NO_SNAPSHOT, RestoreOfferPolicy.decide(0, null, dismissed = false))
        assertEquals(
            "a snapshot that restores nothing is not a restore",
            RestoreOffer.NO_SNAPSHOT,
            RestoreOfferPolicy.decide(0, SnapshotSummary(now, libraryItemCount = 0), dismissed = false),
        )
    }

    @Test
    fun `dismissing it on this device stops the offer`() {
        assertEquals(RestoreOffer.DISMISSED, RestoreOfferPolicy.decide(0, snapshot, dismissed = true))
        assertFalse(RestoreOfferPolicy.shouldOffer(0, snapshot, dismissed = true))
    }
}
