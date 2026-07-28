package com.forgeandfable.domain.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamRefreshSessionControllerTest {
    private val first = StreamRefreshDescriptor(
        sourceType = StreamRefreshDescriptor.SourceType.REAL_DEBRID,
        itemId = "book-1",
        fileIds = listOf("part-1", "part-2"),
    )
    private val second = first.copy(itemId = "book-2", fileIds = listOf("only-part"))

    @Test fun `repeated errors permit one retry per explicit playback`() {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first)

        assertNotNull(controller.claimRefresh(positionMs = 12_345L))
        assertNull(controller.claimRefresh(positionMs = 12_346L))
    }

    @Test fun `only explicit load resets retry gate while refresh reload retains it`() {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first)
        val attempt = controller.claimRefresh(10L)!!

        assertTrue(controller.acceptRefreshReload(attempt, first.copy(partDurationsMs = listOf(100L, 200L))))
        assertNull(controller.claimRefresh(20L))

        controller.beginExplicitLoad(first)
        assertNotNull(controller.claimRefresh(30L))
    }

    @Test fun `new explicit load invalidates an in flight refresh completion`() = runTest {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first)
        val attempt = controller.claimRefresh(7_000L)!!
        val release = CompletableDeferred<Unit>()
        val completion = async {
            release.await()
            controller.acceptRefreshReload(attempt, first)
        }

        controller.beginExplicitLoad(second)
        release.complete(Unit)

        assertFalse(completion.await())
    }

    @Test fun `ownership includes descriptor identity not generation alone`() {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first)
        val attempt = controller.claimRefresh(1L)!!

        assertFalse(controller.owns(attempt.copy(descriptor = second)))
    }

    @Test fun `single file refresh preserves captured book wide position`() {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first.copy(fileIds = listOf("only-part")))

        assertEquals(54_321L, controller.claimRefresh(54_321L)!!.positionMs)
    }

    @Test fun `multipart refresh preserves established book wide position input`() {
        val partDurations = listOf(60_000L, 90_000L)
        val partIndex = 1
        val inPartPosition = 15_000L
        val bookWidePosition = partDurations.take(partIndex).sum() + inPartPosition
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first.copy(partDurationsMs = partDurations))

        assertEquals(75_000L, controller.claimRefresh(bookWidePosition)!!.positionMs)
    }

    @Test fun `failed refresh consumes retry and cannot recurse`() {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first)
        assertNotNull(controller.claimRefresh(100L))
        assertNull(controller.claimRefresh(100L))
    }
    @Test fun `explicit cancellation reaches registered refresh job without reload`() = runTest {
        val owner = StreamRefreshJobOwner()
        val entered = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        var reloads = 0
        owner.beginRefreshRegistration()
        val job = launch {
            try {
                entered.complete(Unit)
                awaitCancellation()
                reloads += 1
            } finally {
                cancelled.complete(Unit)
            }
        }
        owner.replace(job)
        entered.await()

        owner.cancelForExplicitLoad()

        cancelled.await()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(0, reloads)
    }

    @Test fun `timeline seam captures and resolves single file position`() {
        val captured = RefreshPlaybackTimeline.captureBookPosition(0, 12_345L, emptyList())
        assertEquals(12_345L, captured)
        assertEquals(12_345L, RefreshPlaybackTimeline.resolveSeek(captured, emptyList()).second)
    }

    @Test fun `timeline seam captures and resolves multipart position`() {
        val durations = listOf(60_000L, 90_000L)
        val captured = RefreshPlaybackTimeline.captureBookPosition(1, 15_000L, durations)
        assertEquals(75_000L, captured)
        assertEquals(1 to 15_000L, RefreshPlaybackTimeline.resolveSeek(captured, durations))
    }

    @Test fun `remote restore resolver clears ordinary failures but preserves cancellation`() = runTest {
        val ordinary = RemotePlaybackRestoreResolver.resolve(first, { _: StreamRefreshDescriptor -> throw IllegalStateException("resolver failed") })
        assertNull(ordinary)
        try {
            RemotePlaybackRestoreResolver.resolve(first, { _: StreamRefreshDescriptor -> throw kotlinx.coroutines.CancellationException("cancel") })
            throw AssertionError("cancellation was swallowed")
        } catch (_: kotlinx.coroutines.CancellationException) {
            assertTrue(true)
        }
    }

}
