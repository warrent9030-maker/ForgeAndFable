package com.forgeandfable.domain.pdf

/**
 * Recolours a rendered PDF page for a dark reading theme.
 *
 * `PdfRenderer` always draws on white paper with black ink, which is correct
 * only for a light page. Rather than inverting the image, each neutral pixel is
 * mapped between the theme's paper and ink by its own luminance, so text keeps
 * its weight and antialiasing reads smoothly. Saturated pixels are left alone —
 * a colour illustration in a book keeps its colours — and a page that is mostly
 * mid-tone greys (a scanned photograph, a half-tone plate) is left exactly as
 * drawn, because inverting a photograph is worse than a light page.
 */
object PdfNightMode {
    /**
     * Maps [pixels] onto [paper] and [ink] in place. Returns false, leaving the
     * page untouched, when it looks photographic.
     */
    fun transform(pixels: IntArray, paper: Int, ink: Int): Boolean {
        if (pixels.isEmpty()) return false
        var midNeutral = 0
        for (pixel in pixels) {
            val red = pixel shr 16 and 0xff
            val green = pixel shr 8 and 0xff
            val blue = pixel and 0xff
            if (chroma(red, green, blue) > CHROMA_TOLERANCE) continue
            if (luminance(red, green, blue) in MID_LOW..MID_HIGH) midNeutral++
        }
        if (midNeutral * 100L > pixels.size.toLong() * MAX_MID_NEUTRAL_PERCENT) return false

        val paperRed = paper shr 16 and 0xff
        val paperGreen = paper shr 8 and 0xff
        val paperBlue = paper and 0xff
        val inkRed = ink shr 16 and 0xff
        val inkGreen = ink shr 8 and 0xff
        val inkBlue = ink and 0xff
        for (index in pixels.indices) {
            val pixel = pixels[index]
            val red = pixel shr 16 and 0xff
            val green = pixel shr 8 and 0xff
            val blue = pixel and 0xff
            if (chroma(red, green, blue) > CHROMA_TOLERANCE) continue
            // 1 is the page's paper, 0 its darkest ink.
            val paperWeight = luminance(red, green, blue) / 255f
            pixels[index] = OPAQUE or
                (blend(paperRed, inkRed, paperWeight) shl 16) or
                (blend(paperGreen, inkGreen, paperWeight) shl 8) or
                blend(paperBlue, inkBlue, paperWeight)
        }
        return true
    }

    private fun blend(paper: Int, ink: Int, paperWeight: Float): Int =
        (paper * paperWeight + ink * (1f - paperWeight)).toInt().coerceIn(0, 0xff)

    private fun luminance(red: Int, green: Int, blue: Int): Int =
        (red * 299 + green * 587 + blue * 114) / 1000

    private fun chroma(red: Int, green: Int, blue: Int): Int =
        maxOf(red, green, blue) - minOf(red, green, blue)

    private const val OPAQUE = 0xff000000.toInt()
    private const val CHROMA_TOLERANCE = 24
    private const val MID_LOW = 40
    private const val MID_HIGH = 215
    private const val MAX_MID_NEUTRAL_PERCENT = 30L
}
