package com.forgeandfable.domain.search

import com.forgeandfable.domain.model.MediaFormat

/**
 * Which ebook format to take when a source offers the same book in several.
 * EPUB is what the reader handles best; the Kindle formats (MOBI, AZW3) are
 * kept only when there is no EPUB beside them.
 */
object EbookFormatPreference {
    private val KINDLE_FORMATS = setOf(MediaFormat.MOBI, MediaFormat.AZW3)

    /** Drops Kindle-format entries when an EPUB is among [items]; otherwise returns them unchanged. */
    fun <T> preferEpub(items: List<T>, formatOf: (T) -> MediaFormat): List<T> =
        if (items.any { formatOf(it) == MediaFormat.EPUB }) {
            items.filterNot { formatOf(it) in KINDLE_FORMATS }
        } else {
            items
        }

    /**
     * Ranking nudge for an ebook search result in [format]. It orders otherwise
     * equal results; it is kept below the debrid cache boost on purpose, so a
     * copy that is ready now still beats one that would have to download.
     */
    fun sourceScore(format: MediaFormat): Int = when (format) {
        MediaFormat.EPUB -> 8
        MediaFormat.MOBI -> -2
        MediaFormat.AZW3 -> -4
        else -> 0
    }
}
