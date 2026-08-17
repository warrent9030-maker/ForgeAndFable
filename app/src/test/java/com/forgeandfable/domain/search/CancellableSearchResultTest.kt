package com.forgeandfable.domain.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

class CancellableSearchResultTest {

    @Test
    fun cancelledResultIsRethrownInsteadOfPublishedAsFailure() {
        val result = Result.failure<Unit>(CancellationException("cancelled"))
        try {
            result.rethrowIfCancelled()
            fail("expected CancellationException")
        } catch (_: CancellationException) {
            // expected
        }
    }

    @Test
    fun ordinaryFailuresStayFailures() {
        val result = Result.failure<Unit>(IllegalStateException("offline"))
        result.rethrowIfCancelled()
        assertTrue(result.isFailure)
    }

    @Test
    fun staleGenerationIsNotCurrent() {
        assertTrue(isCurrentSearch(startedGeneration = 4L, currentGeneration = 4L))
        assertFalse(isCurrentSearch(startedGeneration = 3L, currentGeneration = 4L))
    }
}
