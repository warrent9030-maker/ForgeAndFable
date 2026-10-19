package com.forgeandfable.domain.billing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLeaseControllerTest {
    private val active = EntitlementState(loading = false, trialStatus = TrialStatus.ACTIVE)
    private val expired = active.copy(trialStatus = TrialStatus.EXPIRED)

    @Test fun `loading cannot flash a grant or authorize a new session`() {
        assertFalse(SessionLeaseController().authorize(1, MediaMode.AUDIO, EntitlementState()))
    }

    @Test fun `paid ownership takes precedence over expired trial and remains offline`() {
        assertTrue(AccessPolicy.canStartSession(expired.copy(lifetimeOwned = true)))
        assertFalse(AccessPolicy.canStartSession(expired))
    }

    @Test fun `chapters and focus recovery of same book retain audio lease after expiry`() {
        val sessions = SessionLeaseController()
        assertTrue(sessions.authorize(1, MediaMode.AUDIO, active))
        repeat(20) { assertTrue(sessions.authorize(1, MediaMode.AUDIO, expired)) }
    }

    @Test fun `explicit pause sleep stop end book and service stop terminate audio lease`() {
        repeat(4) {
            val sessions = SessionLeaseController()
            assertTrue(sessions.authorize(1, MediaMode.AUDIO, active))
            sessions.end(mode = MediaMode.AUDIO)
            assertFalse(sessions.authorize(1, MediaMode.AUDIO, expired))
        }
    }

    @Test fun `pause before expiry is not active at expiry`() {
        val sessions = SessionLeaseController()
        sessions.authorize(1, MediaMode.AUDIO, active)
        sessions.end()
        assertFalse(sessions.authorize(1, MediaMode.AUDIO, expired))
    }

    @Test fun `reader rotation and background preserve lease until navigation exit`() {
        val sessions = SessionLeaseController()
        assertTrue(sessions.authorize(1, MediaMode.READER, active))
        assertTrue(sessions.authorize(1, MediaMode.READER, expired))
        sessions.end(1, MediaMode.READER)
        assertFalse(sessions.authorize(1, MediaMode.READER, expired))
    }

    @Test fun `switch item or mode does not transfer lease and ends old session`() {
        val sessions = SessionLeaseController()
        sessions.authorize(1, MediaMode.AUDIO, active)
        assertFalse(sessions.authorize(2, MediaMode.AUDIO, expired))
        assertFalse(sessions.authorize(1, MediaMode.AUDIO, expired))
        sessions.authorize(1, MediaMode.AUDIO, active)
        assertFalse(sessions.authorize(1, MediaMode.READER, expired))
    }

    @Test fun `stale reader closure cannot end different current audio lease`() {
        val sessions = SessionLeaseController()
        sessions.authorize(2, MediaMode.AUDIO, active)
        sessions.end(1, MediaMode.READER)
        assertTrue(sessions.authorize(2, MediaMode.AUDIO, expired))
    }

    @Test fun `process recreation never restores an old session lease`() {
        SessionLeaseController().authorize(1, MediaMode.READER, active)
        assertFalse(SessionLeaseController().authorize(1, MediaMode.READER, expired))
    }

    @Test fun `new reader navigation entry cannot inherit expired same-item lease`() {
        val sessions = SessionLeaseController()
        val oldEntry = Any()
        val newEntry = Any()
        assertTrue(sessions.authorize(1, MediaMode.READER, active, oldEntry))
        assertFalse(sessions.authorize(1, MediaMode.READER, expired, newEntry))
    }

    @Test fun `old reader disposal cannot end a new same-item entry`() {
        val sessions = SessionLeaseController()
        val oldEntry = Any()
        val newEntry = Any()
        sessions.authorize(1, MediaMode.READER, active, oldEntry)
        sessions.authorize(1, MediaMode.READER, active, newEntry)
        sessions.end(1, MediaMode.READER, oldEntry)
        assertTrue(sessions.hasLease(1, MediaMode.READER, newEntry))
        assertTrue(sessions.authorize(1, MediaMode.READER, expired, newEntry))
        sessions.end(1, MediaMode.READER, newEntry)
        assertFalse(sessions.authorize(1, MediaMode.READER, expired, newEntry))
    }

    @Test fun `reader owner uses identity rather than value equality`() {
        val sessions = SessionLeaseController()
        data class Entry(val name: String)
        val original = Entry("same-item")
        val other = Entry("same-item")
        sessions.authorize(1, MediaMode.READER, active, original)
        sessions.end(1, MediaMode.READER, other)
        assertTrue(sessions.hasLease(1, MediaMode.READER, original))
        assertFalse(sessions.hasLease(1, MediaMode.READER, other))
        assertFalse(sessions.authorize(1, MediaMode.READER, expired, other))
    }

    @Test fun `queuing without authorize cannot create a lease`() {
        val sessions = SessionLeaseController()
        assertFalse(sessions.hasLease(1, MediaMode.AUDIO))
        assertFalse(sessions.authorize(1, MediaMode.AUDIO, expired))
    }
}
