package com.forgeandfable.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class BookTimelineTest {

    @Test
    fun `resolvePosition is identity for single file`() {
        assertEquals(0 to 5_000L, BookTimeline.resolvePosition(5_000L, emptyList()))
        assertEquals(0 to 0L, BookTimeline.resolvePosition(0L, emptyList()))
    }

    @Test
    fun `resolvePosition lands in first part before its duration`() {
        val parts = listOf(60_000L, 60_000L, 30_000L)
        assertEquals(0 to 0L, BookTimeline.resolvePosition(0L, parts))
        assertEquals(0 to 59_999L, BookTimeline.resolvePosition(59_999L, parts))
    }

    @Test
    fun `resolvePosition crosses into subsequent parts at cumulative offset`() {
        val parts = listOf(60_000L, 60_000L, 30_000L)
        // 60s book-wide -> part 1 offset 0
        assertEquals(1 to 0L, BookTimeline.resolvePosition(60_000L, parts))
        assertEquals(1 to 45_000L, BookTimeline.resolvePosition(105_000L, parts))
        // 120s book-wide -> part 2 offset 0
        assertEquals(2 to 0L, BookTimeline.resolvePosition(120_000L, parts))
    }

    @Test
    fun `resolvePosition overflows into last part beyond total duration`() {
        val parts = listOf(60_000L, 60_000L)
        // Seeking past the end clamps into the final part.
        assertEquals(1 to 70_000L, BookTimeline.resolvePosition(130_000L, parts))
    }

    @Test
    fun `resolvePosition never returns negative offset`() {
        assertEquals(0 to 0L, BookTimeline.resolvePosition(-100L, listOf(60_000L, 60_000L)))
    }

    @Test
    fun `totalDurationMs sums parts`() {
        assertEquals(150_000L, BookTimeline.totalDurationMs(listOf(60_000L, 60_000L, 30_000L)))
        assertEquals(0L, BookTimeline.totalDurationMs(emptyList()))
    }

    @Test
    fun `totalDurationMs treats negative durations as zero`() {
        assertEquals(60_000L, BookTimeline.totalDurationMs(listOf(60_000L, -10_000L)))
    }

    @Test
    fun `bookPositionMs sums prefix offsets for current window`() {
        val parts = listOf(60_000L, 60_000L, 30_000L)
        assertEquals(5_000L, BookTimeline.bookPositionMs(0, 5_000L, parts))
        assertEquals(60_000L, BookTimeline.bookPositionMs(1, 0L, parts))
        assertEquals(105_000L, BookTimeline.bookPositionMs(1, 45_000L, parts))
        assertEquals(120_000L, BookTimeline.bookPositionMs(2, 0L, parts))
    }

    @Test
    fun `bookPositionMs is identity with no part list`() {
        assertEquals(5_000L, BookTimeline.bookPositionMs(0, 5_000L, emptyList()))
    }

    @Test
    fun `bookPositionMs clamps window index into range`() {
        // Defensive: out-of-range window should not throw; clamps to first part.
        val parts = listOf(60_000L, 60_000L)
        assertEquals(5_000L, BookTimeline.bookPositionMs(-1, 5_000L, parts))
    }

    @Test
    fun `bookPositionMs and resolvePosition round-trip`() {
        val parts = listOf(60_000L, 60_000L, 30_000L)
        for (bookMs in listOf(0L, 5_000L, 59_999L, 60_000L, 105_000L, 120_000L, 145_000L)) {
            val (window, offset) = BookTimeline.resolvePosition(bookMs, parts)
            val reconstructed = BookTimeline.bookPositionMs(window, offset, parts)
            assertEquals("round-trip failed for $bookMs", bookMs, reconstructed)
        }
    }
}
