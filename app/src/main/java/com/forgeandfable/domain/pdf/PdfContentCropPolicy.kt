package com.forgeandfable.domain.pdf

/**
 * Bounds for the meaningful content inside a rendered PDF page.
 * Coordinates are inclusive at the top/left and exclusive at the bottom/right.
 */
data class PdfContentBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Finds scanner margins without making assumptions about the book's page orientation.
 *
 * Many illustrated editions are portrait artwork placed inside a landscape PDF canvas. The
 * PDF is valid, but showing the entire canvas on a phone makes the actual page look tiny. We
 * only crop when all four corners are demonstrably near-white, so full-bleed and dark pages
 * retain their original composition.
 */
object PdfContentCropPolicy {
    fun findBounds(
        width: Int,
        height: Int,
        pixels: IntArray,
    ): PdfContentBounds? {
        require(pixels.size >= width * height) { "Pixel buffer is smaller than the PDF page." }
        return findBounds(width, height) { x, y -> pixels[y * width + x] }
    }

    fun findBounds(
        width: Int,
        height: Int,
        pixelAt: (x: Int, y: Int) -> Int,
    ): PdfContentBounds? {
        if (width < MIN_DIMENSION || height < MIN_DIMENSION) return null
        val corners = listOf(
            pixelAt(0, 0),
            pixelAt(width - 1, 0),
            pixelAt(0, height - 1),
            pixelAt(width - 1, height - 1),
        )
        if (corners.any { !isNearWhite(it) }) return null

        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (!isNearWhite(pixelAt(x, y))) {
                    left = minOf(left, x)
                    top = minOf(top, y)
                    right = maxOf(right, x)
                    bottom = maxOf(bottom, y)
                }
            }
        }
        if (right < left || bottom < top) return null

        val paddingX = maxOf(PADDING_PX, width / 100)
        val paddingY = maxOf(PADDING_PX, height / 100)
        val bounds = PdfContentBounds(
            left = (left - paddingX).coerceAtLeast(0),
            top = (top - paddingY).coerceAtLeast(0),
            right = (right + 1 + paddingX).coerceAtMost(width),
            bottom = (bottom + 1 + paddingY).coerceAtMost(height),
        )

        // Avoid changing ordinary pages where the printable area already fills the canvas.
        val retainedArea = bounds.width.toLong() * bounds.height.toLong()
        val pageArea = width.toLong() * height.toLong()
        if (retainedArea >= pageArea * MIN_RETAINED_AREA) return null
        return bounds.takeIf { it.width >= MIN_DIMENSION && it.height >= MIN_DIMENSION }
    }

    private fun isNearWhite(color: Int): Boolean {
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        return red >= WHITE_THRESHOLD && green >= WHITE_THRESHOLD && blue >= WHITE_THRESHOLD
    }

    private const val WHITE_THRESHOLD = 245
    private const val PADDING_PX = 8
    private const val MIN_DIMENSION = 32
    private const val MIN_RETAINED_AREA = 0.92
}
