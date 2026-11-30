package com.forgeandfable.ui.screens.settings

import androidx.compose.ui.graphics.Color
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.Primary
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** lens ux-2026-11-01-2: text on a selected setting chip must stand out from the gold. */
class SelectedChipContrastTest {
    @Test
    fun `selected chip text reads at 4_5 to 1 or better`() {
        val ratio = contrast(SelectedChipContent, Primary)
        assertTrue("ratio $ratio", ratio >= 4.5)
        // What it replaced, for the record.
        assertTrue(contrast(OnSurface, Primary) < 2.0)
    }

    /** WCAG 2 contrast ratio. */
    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double = if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }
}
