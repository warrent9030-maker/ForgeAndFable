package com.forgeandfable.domain.epub

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reader paints its loading, error and audio-placeholder states on the
 * themed page colour using theme ink and accent (see ReaderScreen). The
 * palette therefore has to hold WCAG contrast on every theme — including the
 * light page, where the app's dark-surface constants are invisible.
 */
class ReaderThemeContrastTest {

    private fun channel(hex: String, start: Int): Double {
        val v = hex.substring(start, start + 2).toInt(16) / 255.0
        return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
    }

    private fun luminance(hex: String): Double =
        0.2126 * channel(hex, 1) + 0.7152 * channel(hex, 3) + 0.0722 * channel(hex, 5)

    /** Contrast when text of [fgLum] is drawn at [alpha] opacity over [bgLum]. */
    private fun blendedContrast(fgLum: Double, bgLum: Double, alpha: Double): Double {
        val effective = alpha * fgLum + (1 - alpha) * bgLum
        val (hi, lo) = if (effective >= bgLum) effective to bgLum else bgLum to effective
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun contrast(fgLum: Double, bgLum: Double) = blendedContrast(fgLum, bgLum, 1.0)

    @Test
    fun textColorMeetsAaOnEveryThemePage() {
        ReaderTheme.entries.forEach { theme ->
            val ratio = contrast(luminance(theme.textColor), luminance(theme.backgroundColor))
            assertTrue("${theme.id} text ${"%.2f".format(ratio)}:1", ratio >= 4.5)
        }
    }

    /** The secondary ink ReaderScreen uses for subtitles and hints is 90% ink. */
    @Test
    fun secondaryInkAtNinetyPercentMeetsAaOnEveryThemePage() {
        ReaderTheme.entries.forEach { theme ->
            val ratio = blendedContrast(luminance(theme.textColor), luminance(theme.backgroundColor), 0.9)
            assertTrue("${theme.id} secondary ink ${"%.2f".format(ratio)}:1", ratio >= 4.5)
        }
    }

    /** Icons and the loading spinner need only the 3:1 non-text minimum. */
    @Test
    fun accentColorMeetsNonTextMinimumOnEveryThemePage() {
        ReaderTheme.entries.forEach { theme ->
            val ratio = contrast(luminance(theme.accentColor), luminance(theme.backgroundColor))
            assertTrue("${theme.id} accent ${"%.2f".format(ratio)}:1", ratio >= 3.0)
        }
    }
}
