package com.forgeandfable.domain.readaloud

import java.text.BreakIterator
import java.text.StringCharacterIterator
import java.util.Locale

/** A stretch of chapter text spoken as one utterance: raw offsets [start, end) into the chapter text. */
data class SpeechChunk(val start: Int, val end: Int)

/**
 * Splits chapter text into sentence-sized utterances and maps between those
 * utterances and reading positions.
 *
 * Offsets index the chapter's visible text as `BookSearch.chapterText` builds
 * it, which is also the page's body text, so the reader can mark the sentence
 * being spoken.
 */
object SpeechChunker {
    /** Sentences shorter than this ride along with the next one, so "Oh!" is not its own pause. */
    const val MIN_CHUNK_CHARS = 24

    /**
     * @param blockBreaks offsets where paragraphs, headings and other blocks
     *   meet; an utterance never runs across one, so each block ends with a pause.
     */
    fun chunk(
        text: String,
        locale: Locale = Locale.getDefault(),
        maxChars: Int = 1_000,
        blockBreaks: List<Int> = emptyList(),
    ): List<SpeechChunk> {
        require(maxChars >= MIN_CHUNK_CHARS) { "maxChars too small" }
        // Line breaks in book markup are source formatting, but BreakIterator
        // ends a sentence at every one. Same-length copy, so offsets still hold.
        val flat = String(CharArray(text.length) { i -> if (text[i] in LINE_SEPARATORS) ' ' else text[i] })
        val bounds = (listOf(0) + blockBreaks.filter { it in 1 until text.length } + text.length)
            .distinct()
            .sorted()
        return bounds.zipWithNext().flatMap { (from, to) -> chunkBlock(text, flat, from, to, locale, maxChars) }
    }

    private fun chunkBlock(
        text: String,
        flat: String,
        from: Int,
        to: Int,
        locale: Locale,
        maxChars: Int,
    ): List<SpeechChunk> {
        val sentences = mutableListOf<SpeechChunk>()
        val iterator = BreakIterator.getSentenceInstance(locale).apply {
            setText(StringCharacterIterator(flat, from, to, from))
        }
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            trimmed(text, start, end)?.let { sentences += it }
            start = end
            end = iterator.next()
        }

        val merged = mutableListOf<SpeechChunk>()
        var pending: SpeechChunk? = null
        for (sentence in sentences) {
            val candidate = pending?.let { SpeechChunk(it.start, sentence.end) } ?: sentence
            pending = if (candidate.length < MIN_CHUNK_CHARS && candidate.length <= maxChars) {
                candidate
            } else {
                merged += candidate
                null
            }
        }
        pending?.let { leftover ->
            val last = merged.lastOrNull()
            if (last != null && leftover.end - last.start <= maxChars) {
                merged[merged.lastIndex] = SpeechChunk(last.start, leftover.end)
            } else {
                merged += leftover
            }
        }
        return merged.flatMap { splitLong(text, it, maxChars) }
    }

    /** Index of the chunk containing [offset], or the next one after it; the last chunk past the end. */
    fun chunkIndexAt(chunks: List<SpeechChunk>, offset: Int): Int {
        if (chunks.isEmpty()) return -1
        val index = chunks.indexOfFirst { offset < it.end }
        return if (index >= 0) index else chunks.lastIndex
    }

    /** How far through the chapter a chunk starts, for saving reading progress. */
    fun chapterFraction(chunk: SpeechChunk?, textLength: Int): Double =
        if (chunk == null || textLength <= 0) 0.0 else (chunk.start.toDouble() / textLength).coerceIn(0.0, 1.0)

    private val SpeechChunk.length get() = end - start

    private val LINE_SEPARATORS = setOf('\n', '\r', Char(0x0085), Char(0x2028), Char(0x2029))

    private fun trimmed(text: String, start: Int, end: Int): SpeechChunk? {
        var s = start
        var e = end
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        return if (e > s) SpeechChunk(s, e) else null
    }

    /** Splits an over-long sentence at the last space before the limit, so engines that cap input still read it. */
    private fun splitLong(text: String, chunk: SpeechChunk, maxChars: Int): List<SpeechChunk> {
        if (chunk.length <= maxChars) return listOf(chunk)
        val parts = mutableListOf<SpeechChunk>()
        var start = chunk.start
        while (chunk.end - start > maxChars) {
            val limit = start + maxChars
            val space = (limit downTo start + maxChars / 2).firstOrNull { text[it].isWhitespace() } ?: limit
            trimmed(text, start, space)?.let { parts += it }
            start = space
        }
        trimmed(text, start, chunk.end)?.let { parts += it }
        return parts
    }
}
