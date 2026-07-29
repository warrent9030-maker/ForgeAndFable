package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoPlaybackResolverTest {
    @Test
    fun `maps book position to ordered multipart index and offset`() {
        val result = AutoPlaybackResolver.resolve(
            urls = listOf("one", "two", "three"),
            partDurationsMs = listOf(10_000, 20_000, 30_000),
            bookPositionMs = 25_000,
        )!!
        assertEquals(listOf("one", "two", "three"), result.urls)
        assertEquals(1, result.startIndex)
        assertEquals(15_000, result.startPositionMs)
    }

    @Test
    fun `boundary advances to next part and end clamps to final part`() {
        assertEquals(1, AutoPlaybackResolver.resolve(listOf("a", "b"), listOf(10, 20), 10)!!.startIndex)
        val end = AutoPlaybackResolver.resolve(listOf("a", "b"), listOf(10, 20), 99)!!
        assertEquals(1, end.startIndex)
        assertEquals(20, end.startPositionMs)
    }

    @Test
    fun `unknown multipart durations safely starts at beginning`() {
        val result = AutoPlaybackResolver.resolve(listOf("a", "b"), emptyList(), 20_000)!!
        assertEquals(0, result.startIndex)
        assertEquals(0, result.startPositionMs)
    }

    @Test
    fun `stable part ids round trip item id`() {
        val id = AutoPlaybackResolver.partMediaId(42L, 3)
        assertEquals("42:part:3", id)
        assertEquals(42L, AutoPlaybackResolver.libraryItemId(id))
        assertNull(AutoPlaybackResolver.libraryItemId("invalid"))
        assertNull(AutoPlaybackResolver.libraryItemId("invalid:part:3"))
    }
}
