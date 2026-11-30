package com.forgeandfable.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** lens ux-2026-11-01-4: equalizer bands fill from 0 dB, not from the bottom of the range. */
class CenteredFillTest {
    private val range = -12f..12f

    @Test
    fun `a flat band has no fill`() {
        assertEquals(0.5f to 0.5f, centeredFill(0f, range))
    }

    @Test
    fun `a lift fills right of centre and a cut fills left of it`() {
        assertEquals(0.5f to 1f, centeredFill(12f, range))
        assertEquals(0.5f to (19f / 24f), centeredFill(7f, range))
        assertEquals(0.25f to 0.5f, centeredFill(-6f, range))
    }

    @Test
    fun `values outside the range stay on the track`() {
        assertEquals(0f to 0.5f, centeredFill(-40f, range))
    }
}
