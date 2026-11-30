package com.forgeandfable.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** lens ux-2026-11-01-5: the time menu opens at the current value, not at 00:00. */
class TimePickerScrollTest {
    @Test
    fun `the menu scrolls to the current half hour with one row above it`() {
        assertEquals(43 * 126, pickerScrollOffset(22 * 60, rowPx = 126))
        assertEquals(11 * 126, pickerScrollOffset(6 * 60, rowPx = 126))
        assertEquals(0, pickerScrollOffset(0, rowPx = 126))
        assertEquals(0, pickerScrollOffset(30, rowPx = 126))
    }

    @Test
    fun `times between half hours mark the row they fall in`() {
        assertEquals(44, pickerSlot(22 * 60 + 15))
        assertEquals(47, pickerSlot(24 * 60 + 5))
        assertEquals(0, pickerSlot(-10))
    }
}
