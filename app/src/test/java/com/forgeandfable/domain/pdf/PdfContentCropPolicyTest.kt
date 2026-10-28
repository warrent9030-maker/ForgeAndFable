package com.forgeandfable.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfContentCropPolicyTest {
    @Test
    fun cropsWhiteMarginsAroundPortraitContent() {
        val pixels = image(100, 60)
        fill(pixels, 100, 60, 35, 5, 65, 55, DARK)

        val bounds = PdfContentCropPolicy.findBounds(100, 60, pixels)

        requireNotNull(bounds)
        assertEquals(27, bounds.left)
        assertEquals(0, bounds.top)
        assertEquals(73, bounds.right)
        assertEquals(60, bounds.bottom)
    }

    @Test
    fun leavesFullBleedPageUntouched() {
        val pixels = image(100, 60, DARK)

        assertNull(PdfContentCropPolicy.findBounds(100, 60, pixels))
    }

    @Test
    fun leavesPageWithNoContentUntouched() {
        val pixels = image(100, 60)

        assertNull(PdfContentCropPolicy.findBounds(100, 60, pixels))
    }

    @Test
    fun findsTheSameBoxAsAFullScanForScatteredContent() {
        val width = 400
        val height = 300
        val pixels = image(width, height)
        fill(pixels, width, height, 120, 40, 121, 41, DARK) // a lone dot sets the top
        fill(pixels, width, height, 90, 100, 300, 200, DARK)
        fill(pixels, width, height, 310, 250, 311, 251, DARK) // and one sets the bottom right

        val bounds = PdfContentCropPolicy.findBounds(width, height, pixels)

        requireNotNull(bounds)
        // Content spans x 90..310, y 40..250; padding is max(8, size / 100).
        assertEquals(PdfContentBounds(left = 82, top = 32, right = 319, bottom = 259), bounds)
    }

    @Test
    fun aPhoneSizedPageIsFast() {
        // WAR-49: this scan took about 3.5s per page on an emulator (50ms now).
        // A JVM hides most of that cost, so this only guards against gross
        // regressions; the device timing is in the PR.
        val width = 1190
        val height = 1682
        val pixels = image(width, height)
        fill(pixels, width, height, 90, 120, 1100, 1560, DARK)
        PdfContentCropPolicy.findBounds(width, height, pixels) // warm up

        val started = System.nanoTime()
        repeat(10) { PdfContentCropPolicy.findBounds(width, height, pixels) }
        val perPageMs = (System.nanoTime() - started) / 10 / 1_000_000

        assert(perPageMs < 50) { "crop scan took ${perPageMs}ms per page" }
    }

    private fun image(width: Int, height: Int, color: Int = WHITE): IntArray =
        IntArray(width * height) { color }

    private fun fill(
        pixels: IntArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        color: Int,
    ) {
        for (y in top until bottom.coerceAtMost(height)) {
            for (x in left until right.coerceAtMost(width)) {
                pixels[y * width + x] = color
            }
        }
    }

    private companion object {
        const val WHITE = 0xffffffff.toInt()
        const val DARK = 0xff224466.toInt()
    }
}
