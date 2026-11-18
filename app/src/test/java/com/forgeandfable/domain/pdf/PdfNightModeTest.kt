package com.forgeandfable.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfNightModeTest {
    @Test
    fun mapsPaperAndInkOntoTheTheme() {
        val white = 0xffffffff.toInt()
        val black = 0xff000000.toInt()
        val pixels = IntArray(4) { if (it % 2 == 0) white else black }

        assertTrue(PdfNightMode.transform(pixels, paper = DARK_PAPER, ink = DARK_INK))

        assertEquals(DARK_PAPER, pixels[0])
        assertEquals(DARK_INK, pixels[1])
    }

    @Test
    fun midGreyInkStaysBetweenPaperAndInk() {
        val grey = 0xff808080.toInt()
        val pixels = IntArray(100) { 0xffffffff.toInt() }
        pixels[10] = grey

        assertTrue(PdfNightMode.transform(pixels, paper = DARK_PAPER, ink = DARK_INK))

        // Opaque, and between the theme's ink and paper: 50% grey is not full ink.
        assertEquals(0xff, pixels[10] ushr 24)
        val red = pixels[10] shr 16 and 0xff
        val paperRed = DARK_PAPER shr 16 and 0xff
        val inkRed = DARK_INK shr 16 and 0xff
        assertTrue(
            "expected between ink and paper, was $red",
            red in minOf(inkRed, paperRed)..maxOf(inkRed, paperRed),
        )
        assertTrue("50% grey must not become full ink", red != inkRed)
    }

    @Test
    fun colourIllustrationsKeepTheirColours() {
        val orange = 0xffcc6611.toInt()
        val pixels = IntArray(1) { orange }

        PdfNightMode.transform(pixels, paper = DARK_PAPER, ink = DARK_INK)

        assertEquals(orange, pixels[0])
    }

    @Test
    fun aPhotographicPageIsLeftAsRendered() {
        // A grey plate covers the page: inverting it would make it unreadable.
        val pixels = IntArray(100) { 0xff808080.toInt() }

        assertFalse(PdfNightMode.transform(pixels, paper = DARK_PAPER, ink = DARK_INK))

        assertTrue(pixels.all { it == 0xff808080.toInt() })
    }

    @Test
    fun aBlankPageIsNotPhotographic() {
        val pixels = IntArray(100) { 0xffffffff.toInt() }

        assertTrue(PdfNightMode.transform(pixels, paper = DARK_PAPER, ink = DARK_INK))

        assertTrue(pixels.all { it == DARK_PAPER })
    }

    private companion object {
        const val DARK_PAPER = 0xff0b0b0a.toInt()
        const val DARK_INK = 0xfff1eee6.toInt()
    }
}
