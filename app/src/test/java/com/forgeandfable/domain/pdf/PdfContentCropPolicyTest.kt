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
