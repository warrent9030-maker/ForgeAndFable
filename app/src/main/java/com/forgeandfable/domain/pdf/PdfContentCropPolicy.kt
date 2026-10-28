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

    // Inline so pixelAt is not a boxed Function2: called once per pixel, the
    // boxing alone took about 3.5s for one page on an emulator (WAR-49).
    inline fun findBounds(
        width: Int,
        height: Int,
        pixelAt: (x: Int, y: Int) -> Int,
    ): PdfContentBounds? {
        if (width < MIN_DIMENSION || height < MIN_DIMENSION) return null
        if (!isNearWhite(pixelAt(0, 0)) ||
            !isNearWhite(pixelAt(width - 1, 0)) ||
            !isNearWhite(pixelAt(0, height - 1)) ||
            !isNearWhite(pixelAt(width - 1, height - 1))
        ) {
            return null
        }

        // Scan inward from each edge and stop at the first row or column with
        // content. That gives the same box as checking every pixel, but reads
        // little more than the margins.
        var top = 0
        while (top < height && (0 until width).all { x -> isNearWhite(pixelAt(x, top)) }) top++
        if (top == height) return null
        var bottom = height - 1
        while ((0 until width).all { x -> isNearWhite(pixelAt(x, bottom)) }) bottom--
        var left = 0
        while ((top..bottom).all { y -> isNearWhite(pixelAt(left, y)) }) left++
        var right = width - 1
        while ((top..bottom).all { y -> isNearWhite(pixelAt(right, y)) }) right--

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

    @PublishedApi
    internal fun isNearWhite(color: Int): Boolean {
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        return red >= WHITE_THRESHOLD && green >= WHITE_THRESHOLD && blue >= WHITE_THRESHOLD
    }

    @PublishedApi internal const val WHITE_THRESHOLD = 245
    @PublishedApi internal const val PADDING_PX = 8
    @PublishedApi internal const val MIN_DIMENSION = 32
    @PublishedApi internal const val MIN_RETAINED_AREA = 0.92
}
