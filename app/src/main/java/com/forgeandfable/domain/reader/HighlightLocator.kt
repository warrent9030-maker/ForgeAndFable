package com.forgeandfable.domain.reader

/**
 * Where a text-selection highlight sits in a reflowable chapter: character
 * offsets into the chapter body's text content, in document order.
 *
 * Offsets depend only on the chapter's markup, not on how it is laid out, so a
 * highlight lands on the same words after a font-size, margin or theme change.
 * The saved selected text is kept alongside so the renderer can detect a
 * mismatch (for example, markup cleaned differently by a later version) and
 * fall back to finding the text instead.
 *
 * Encoded as `epub:v1;chapter=<i>;start=<n>;end=<m>`. Highlights saved before
 * selection existed carry `chapter:<i>;scroll:<f>` or `page:<n>` and parse to
 * null; they are rendered by searching for their text.
 */
data class EpubTextLocator(
    val chapterIndex: Int,
    val start: Int,
    val end: Int,
) {
    fun encode(): String = "$PREFIX;chapter=$chapterIndex;start=$start;end=$end"

    companion object {
        private const val PREFIX = "epub:v1"

        fun parse(locator: String?): EpubTextLocator? {
            val parts = locator?.split(';') ?: return null
            if (parts.firstOrNull() != PREFIX) return null
            val fields = parts.drop(1).mapNotNull { part ->
                val key = part.substringBefore('=', missingDelimiterValue = "")
                part.substringAfter('=', missingDelimiterValue = "").toIntOrNull()?.let { key to it }
            }.toMap()
            val chapter = fields["chapter"] ?: return null
            val start = fields["start"] ?: return null
            val end = fields["end"] ?: return null
            if (chapter < 0 || start < 0 || end <= start) return null
            return EpubTextLocator(chapter, start, end)
        }
    }
}

/** Highlight colours. Stored by [id] in `HighlightEntity.color`; unknown ids read as [YELLOW]. */
enum class HighlightColor(
    val id: String,
    val label: String,
    /** Opaque swatch for the native picker. */
    val swatchHex: String,
    /** Translucent page fill, so the text keeps its own colour on any reader theme. */
    val cssFill: String,
) {
    YELLOW("yellow", "Yellow", "#F2C94C", "rgba(242, 201, 76, 0.42)"),
    GREEN("green", "Green", "#6FCF97", "rgba(111, 207, 151, 0.40)"),
    BLUE("blue", "Blue", "#56CCF2", "rgba(86, 204, 242, 0.38)"),
    PINK("pink", "Pink", "#F28AB2", "rgba(242, 138, 178, 0.40)");

    companion object {
        fun fromId(id: String?): HighlightColor =
            entries.firstOrNull { it.id == id?.lowercase() } ?: YELLOW
    }
}
