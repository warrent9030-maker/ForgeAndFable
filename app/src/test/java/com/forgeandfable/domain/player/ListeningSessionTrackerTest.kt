package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.ListeningSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListeningSessionTrackerTest {

    private var now = 1_000L
    private val tracker = ListeningSessionTracker(nowMs = { now })

    @Test
    fun flushBeforeMinimumDurationReturnsNullAndResetsState() {
        tracker.onPlayStarted(1L)
        now += 4_999L

        assertNull(tracker.flush())

        now += 60_000L
        assertNull(tracker.flush())
    }

    @Test
    fun flushAtMinimumDurationReturnsSession() {
        tracker.onPlayStarted(1L)
        now += 5_000L

        assertEquals(
            ListeningSessionEntity(
                libraryItemId = 1L,
                startedAt = 1_000L,
                durationMs = 5_000L,
            ),
            tracker.flush(),
        )
    }

    @Test
    fun flushAfterLongerPlaybackReturnsSessionAndClearsIt() {
        tracker.onPlayStarted(7L)
        now += 60_000L

        assertEquals(
            ListeningSessionEntity(
                libraryItemId = 7L,
                startedAt = 1_000L,
                durationMs = 60_000L,
            ),
            tracker.flush(),
        )
        assertNull(tracker.flush())
    }

    @Test
    fun replaysOfSameItemDoNotResetStartTime() {
        assertNull(tracker.onPlayStarted(1L))
        now += 4_000L
        assertNull(tracker.onPlayStarted(1L))
        now += 8_000L

        assertEquals(
            ListeningSessionEntity(
                libraryItemId = 1L,
                startedAt = 1_000L,
                durationMs = 12_000L,
            ),
            tracker.flush(),
        )
    }

    @Test
    fun switchingItemsFlushesPreviousSessionAndStartsNewItem() {
        assertNull(tracker.onPlayStarted(1L))
        now += 10_000L

        val completed = tracker.onPlayStarted(2L)

        assertEquals(
            ListeningSessionEntity(
                libraryItemId = 1L,
                startedAt = 1_000L,
                durationMs = 10_000L,
            ),
            completed,
        )
        now += 6_000L
        assertEquals(
            ListeningSessionEntity(
                libraryItemId = 2L,
                startedAt = 11_000L,
                durationMs = 6_000L,
            ),
            tracker.flush(),
        )
    }

    @Test
    fun switchingItemsDropsPreviousSessionShorterThanMinimum() {
        tracker.onPlayStarted(1L)
        now += 1_000L

        assertNull(tracker.onPlayStarted(2L))

        now += 5_000L
        assertEquals(
            ListeningSessionEntity(
                libraryItemId = 2L,
                startedAt = 2_000L,
                durationMs = 5_000L,
            ),
            tracker.flush(),
        )
    }

    @Test
    fun subMinimumPauseDoesNotLeakPhantomSessionIntoLaterBook() {
        tracker.onPlayStarted(1L)
        now += 2_000L
        assertNull(tracker.flush())

        now += 8_000L
        assertNull(tracker.onPlayStarted(2L))

        now += 6_000L
        assertEquals(
            ListeningSessionEntity(
                libraryItemId = 2L,
                startedAt = 11_000L,
                durationMs = 6_000L,
            ),
            tracker.flush(),
        )
    }

    @Test
    fun flushWithoutActivePlaybackReturnsNull() {
        assertNull(tracker.flush())
    }

    @Test
    fun invalidStartTimestampIsNotReported() {
        now = 0L
        tracker.onPlayStarted(1L)
        now = 10_000L

        assertNull(tracker.flush())
    }

    @Test
    fun customMinimumDurationIsRespected() {
        val shortTracker = ListeningSessionTracker(nowMs = { now }, minDurationMs = 1_000L)
        shortTracker.onPlayStarted(3L)
        now += 1_000L

        assertEquals(1_000L, shortTracker.flush()?.durationMs)
    }
}
