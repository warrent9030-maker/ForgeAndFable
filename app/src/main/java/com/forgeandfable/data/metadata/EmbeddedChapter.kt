package com.forgeandfable.data.metadata

/**
 * A chapter discovered inside a single audio file, before it has been
 * positioned on a book-wide timeline.
 *
 * [startMs]/[endMs] are relative to the source file. For multi-file books the
 * importer offsets these by the cumulative duration of prior parts to produce
 * a book-wide [com.forgeandfable.domain.player.PlayerChapter].
 *
 * @param sourcePartIndex 0-based index of the part file this chapter lives in.
 * @param sourceOffsetMs Chapter start within its source file (== [startMs]).
 */
data class EmbeddedChapter(
    val title: String,
    val startMs: Long,
    val endMs: Long? = null,
    val sourcePartIndex: Int = 0,
    val sourceOffsetMs: Long = startMs,
)
