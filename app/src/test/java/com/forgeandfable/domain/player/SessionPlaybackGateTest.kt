package com.forgeandfable.domain.player

import com.forgeandfable.domain.billing.EntitlementState
import com.forgeandfable.domain.billing.MediaMode
import com.forgeandfable.domain.billing.SessionLeaseController
import com.forgeandfable.domain.billing.TrialStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPlaybackGateTest {
    private val sessions = SessionLeaseController()
    private var access = EntitlementState(loading = false, trialStatus = TrialStatus.ACTIVE)
    private var denied = 0
    private var checks = 0
    private val gate = SessionPlaybackGate(
        authorize = { id -> checks++; sessions.authorize(id, MediaMode.AUDIO, access) },
        endSession = { sessions.end(mode = MediaMode.AUDIO) },
        denied = { denied++ },
    )

    @Test fun `preparation does not start lease and expiry before play is denied`() {
        gate.onSelectionChanged(11)
        assertEquals(0, checks)
        assertFalse(sessions.hasLease(11, MediaMode.AUDIO))
        expire()
        assertFalse(gate.requestPlay(11))
        assertEquals(1, denied)
    }

    @Test fun `active book continues through expiry and part transitions`() {
        assertTrue(gate.requestPlay(11))
        expire()
        repeat(3) {
            gate.onSelectionChanged(11)
            assertTrue(gate.requestPlay(11))
        }
        assertEquals(0, denied)
    }

    @Test fun `explicit pause before expiry cannot keep active session at expiry`() {
        assertTrue(gate.requestPlay(11))
        gate.end()
        expire()
        assertFalse(gate.requestPlay(11))
    }

    @Test fun `explicit pause after expiry requires new access`() {
        assertTrue(gate.requestPlay(11))
        expire()
        gate.end()
        assertFalse(gate.requestPlay(11))
    }

    @Test fun `same book focus and network recovery retain lease`() {
        assertTrue(gate.requestPlay(11))
        expire()
        // Transient interruptions do not call end. A recovery uses the same ID.
        assertTrue(gate.requestPlay(11))
        assertTrue(sessions.hasLease(11, MediaMode.AUDIO))
    }

    @Test fun `next book cannot inherit lease and switching back cannot resurrect it`() {
        assertTrue(gate.requestPlay(11))
        expire()
        assertFalse(gate.requestPlay(12))
        assertFalse(gate.requestPlay(11))
    }

    @Test fun `sleep stop book end service death each end lease`() {
        repeat(3) {
            access = EntitlementState(loading = false, trialStatus = TrialStatus.ACTIVE)
            assertTrue(gate.requestPlay(11))
            expire()
            gate.end()
            assertFalse(gate.requestPlay(11))
        }
    }

    @Test fun `a recreated process has no restored lease`() {
        assertTrue(gate.requestPlay(11))
        expire()
        val recreated = SessionLeaseController()
        assertFalse(recreated.authorize(11, MediaMode.AUDIO, access))
    }

    @Test fun `reader mode switch ends audio continuity`() {
        assertTrue(gate.requestPlay(11))
        assertTrue(sessions.authorize(11, MediaMode.READER, access))
        expire()
        assertFalse(gate.requestPlay(11))
    }

    @Test fun `missing media identity fails closed`() {
        assertFalse(gate.requestPlay(null))
        assertEquals(0, checks)
        assertEquals(1, denied)
    }

    @Test fun `cached lifetime permits a fresh offline start`() {
        access = EntitlementState(loading = false, trialStatus = TrialStatus.EXPIRED, lifetimeOwned = true)
        assertTrue(gate.requestPlay(11))
    }

    @Test fun `loading and unstarted trial do not grant new lease`() {
        access = EntitlementState()
        assertFalse(gate.requestPlay(11))
        access = EntitlementState(loading = false, trialStatus = TrialStatus.NOT_STARTED)
        assertFalse(gate.requestPlay(11))
    }

    private fun expire() {
        access = access.copy(trialStatus = TrialStatus.EXPIRED)
    }
}
