package com.forgeandfable.ui.screens.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverWashTest {

    @Test
    fun `the average covers the whole image, not just the middle`() {
        // A dark border around a pale centre: a bilinear 1x1 downscale reports
        // the centre and loses the border entirely, which washed a black-and-
        // gold cover teal. The mean has to see every pixel.
        val pixels = IntArray(64) { index ->
            if (index in 27..36) 0xFFF0F0F0.toInt() else 0xFF101010.toInt()
        }
        val average = CoverWash.averageArgb(pixels)
        assertNotNull(average)
        val red = (average!! shr 16) and 0xFF
        assertTrue("border must pull the mean down, got $red", red < 0x50)
    }

    @Test
    fun `a black and gold cover averages to a warm hue`() {
        // The real Project Hail Mary case: mostly black with gold streaks.
        val pixels = IntArray(100) { index ->
            if (index < 20) 0xFFDAA520.toInt() else 0xFF000000.toInt()
        }
        val tint = CoverWash.averageArgb(pixels)?.let(CoverWash::washTint)
        assertNotNull(tint)
        assertTrue("expected a warm hue, got ${hueOf(tint!!)}", hueOf(tint) in 30f..60f)
    }

    @Test
    fun `transparent margins are not counted as black`() {
        val pixels = IntArray(100) { index ->
            if (index < 50) 0x00000000 else 0xFF6E93AE.toInt()
        }
        assertEquals(0xFF6E93AE.toInt(), CoverWash.averageArgb(pixels))
    }

    @Test
    fun `a fully transparent image has no average`() {
        assertNull(CoverWash.averageArgb(IntArray(16) { 0x00000000 }))
        assertNull(CoverWash.averageArgb(IntArray(0)))
    }

    @Test
    fun `greyscale covers have no usable hue`() {
        assertNull(CoverWash.washTint(0xFF000000.toInt()))
        assertNull(CoverWash.washTint(0xFF808080.toInt()))
        assertNull(CoverWash.washTint(0xFFFFFFFF.toInt()))
    }

    @Test
    fun `near-greyscale covers fall back rather than amplifying noise`() {
        // A photographic cover averaging to a barely-warm grey: boosting this to
        // the minimum saturation would invent a hue that isn't really there.
        assertNull(CoverWash.washTint(0xFF868280.toInt()))
    }

    @Test
    fun `a saturated cover is pulled down into the palette range`() {
        val tint = CoverWash.washTint(0xFF00A2FF.toInt())
        assertNotNull(tint)
        assertTrue(saturationOf(tint!!) <= 0.56f)
        assertTrue(lightnessOf(tint) in 0.39f..0.63f)
    }

    @Test
    fun `a dark cover is lifted into the palette range`() {
        val tint = CoverWash.washTint(0xFF10203A.toInt())
        assertNotNull(tint)
        assertTrue(lightnessOf(tint!!) >= 0.39f)
        assertTrue(saturationOf(tint) >= 0.21f)
    }

    @Test
    fun `hue survives the clamp`() {
        // The mockup's wash is a desaturated blue; a blue cover must stay blue
        // rather than being normalised toward the gold.
        val tint = CoverWash.washTint(0xFF6E93AE.toInt())
        assertNotNull(tint)
        assertTrue(hueOf(tint!!) in 180f..250f)
    }

    @Test
    fun `result is fully opaque so the wash controls its own alpha`() {
        val tint = CoverWash.washTint(0x4400A2FF)
        assertNotNull(tint)
        assertEquals(0xFF, (tint!! shr 24) and 0xFF)
    }

    private fun componentsOf(argb: Int): Triple<Float, Float, Float> = Triple(
        ((argb shr 16) and 0xFF) / 255f,
        ((argb shr 8) and 0xFF) / 255f,
        (argb and 0xFF) / 255f,
    )

    private fun lightnessOf(argb: Int): Float {
        val (r, g, b) = componentsOf(argb)
        return (maxOf(r, g, b) + minOf(r, g, b)) / 2f
    }

    private fun saturationOf(argb: Int): Float {
        val (r, g, b) = componentsOf(argb)
        val delta = maxOf(r, g, b) - minOf(r, g, b)
        if (delta == 0f) return 0f
        val lightness = lightnessOf(argb)
        return delta / (1f - kotlin.math.abs(2f * lightness - 1f))
    }

    private fun hueOf(argb: Int): Float {
        val (r, g, b) = componentsOf(argb)
        val maxC = maxOf(r, g, b)
        val delta = maxC - minOf(r, g, b)
        if (delta == 0f) return 0f
        val hue = when (maxC) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        return if (hue < 0f) hue + 360f else hue
    }
}
