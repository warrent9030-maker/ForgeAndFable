package com.forgeandfable.domain.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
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

        assertNotNull(controller.beginRefresh(positionMs = 12_345L))
        assertNull(controller.beginRefresh(positionMs = 12_346L))
    }

    @Test fun `only explicit load resets retry gate while refresh reload retains it`() {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first)
        val attempt = controller.beginRefresh(10L)!!

        assertTrue(controller.acceptRefreshReload(attempt, first.copy(partDurationsMs = listOf(100L, 200L))))
        assertNull(controller.beginRefresh(20L))

        controller.beginExplicitLoad(first)
        assertNotNull(controller.beginRefresh(30L))
    }

    @Test fun `new explicit load invalidates an in flight refresh completion`() = runTest {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first)
        val attempt = controller.beginRefresh(7_000L)!!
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
        val attempt = controller.beginRefresh(1L)!!

        assertFalse(controller.owns(attempt.copy(descriptor = second)))
    }

    @Test fun `single file refresh preserves captured book wide position`() {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first.copy(fileIds = listOf("only-part")))

        assertEquals(54_321L, controller.beginRefresh(54_321L)!!.positionMs)
    }

    @Test fun `multipart refresh preserves established book wide position input`() {
        val partDurations = listOf(60_000L, 90_000L)
        val partIndex = 1
        val inPartPosition = 15_000L
        val bookWidePosition = partDurations.take(partIndex).sum() + inPartPosition
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first.copy(partDurationsMs = partDurations))

        assertEquals(75_000L, controller.beginRefresh(bookWidePosition)!!.positionMs)
    }

    @Test fun `failed refresh consumes retry and cannot recurse`() {
        val controller = StreamRefreshSessionController()
        controller.beginExplicitLoad(first)

        assertNotNull(controller.beginRefresh(100L))
        assertNull(controller.beginRefresh(100L))
    }
}
