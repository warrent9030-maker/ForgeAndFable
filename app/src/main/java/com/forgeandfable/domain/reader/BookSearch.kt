package com.forgeandfable.domain.reader

import java.text.Normalizer

/** One match: where it is, and a short excerpt with the match at [matchStart] until [matchEnd]. */
data class BookSearchHit(
    val chapterIndex: Int,
    /** Which match this is within its chapter, counting from 0; the page uses it to find the same one. */
    val ordinal: Int,
    val snippet: String,
    val matchStart: Int,
    val matchEnd: Int,
)

data class BookSearchResult(val hits: List<BookSearchHit>, val truncated: Boolean)

/**
 * A chapter's text prepared for searching. Built once per book session and
 * reused for every query.
 */
class SearchableChapter(val chapterIndex: Int, html: String) {
    internal val raw: String = BookSearch.chapterText(html)
    internal val folded: FoldedText = BookSearch.fold(raw)
}

/**
 * Case- and accent-insensitive search across a book's chapters.
 *
 * Text is "folded" one character at a time: lower-cased, decomposed with the
 * combining accents U+0300 to U+036F dropped, and runs of whitespace collapsed
 * to one space. The page script folds the same way, so a hit's [BookSearchHit.ordinal]
 * names the same occurrence when the reader jumps to it.
 */
object BookSearch {
    const val MIN_QUERY_LENGTH = 2

    fun search(
        chapters: List<SearchableChapter>,
        query: String,
        limit: Int = 500,
        checkCancelled: () -> Unit = {},
    ): BookSearchResult {
        val needle = fold(query).text.trim()
        if (needle.length < MIN_QUERY_LENGTH) return BookSearchResult(emptyList(), truncated = false)
        val hits = mutableListOf<BookSearchHit>()
        chapters.forEach { chapter ->
            checkCancelled()
            var ordinal = 0
            var at = chapter.folded.text.indexOf(needle)
            while (at >= 0) {
                if (hits.size == limit) return BookSearchResult(hits, truncated = true)
                hits += hit(chapter, at, needle.length, ordinal)
                ordinal += 1
                at = chapter.folded.text.indexOf(needle, at + needle.length)
            }
        }
        return BookSearchResult(hits, truncated = false)
    }

    private fun hit(chapter: SearchableChapter, at: Int, length: Int, ordinal: Int): BookSearchHit {
        val raw = chapter.raw
        val map = chapter.folded.rawIndex
        val rawStart = map[at]
        val rawEnd = map[at + length - 1] + 1
        val from = (rawStart - SNIPPET_CONTEXT).coerceAtLeast(0)
        val to = (rawEnd + SNIPPET_CONTEXT).coerceAtMost(raw.length)
        val before = (if (from > 0) "…" else "") + oneLine(raw.substring(from, rawStart)).trimStart()
        val match = oneLine(raw.substring(rawStart, rawEnd))
        val after = oneLine(raw.substring(rawEnd, to)).trimEnd() + if (to < raw.length) "…" else ""
        return BookSearchHit(
            chapterIndex = chapter.chapterIndex,
            ordinal = ordinal,
            snippet = before + match + after,
            matchStart = before.length,
            matchEnd = before.length + match.length,
        )
    }

    /** Visible text of a chapter: the body, without markup, scripts or styles, with entities decoded. */
    fun chapterText(html: String): String = chapterTextWithBreaks(html).text

    /**
     * [chapterText] plus the offsets where block elements (paragraphs, headings,
     * list items, line breaks) began or ended, which read-aloud treats as pauses.
     */
    fun chapterTextWithBreaks(html: String): ChapterText {
        val body = (BODY.find(html)?.groupValues?.get(1) ?: html)
            .replace(INVISIBLE_ELEMENTS, "")
            .replace(COMMENTS, "")
        // Tags vanish without leaving a space, as they do in the page's own text,
        // so a word split by inline markup (<i>, <span>) still matches.
        val text = StringBuilder(body.length)
        val breaks = sortedSetOf<Int>()
        var from = 0
        TAG.findAll(body).forEach { tag ->
            text.append(decodeEntities(body.substring(from, tag.range.first)))
            if (BLOCK_TAG.containsMatchIn(tag.value)) breaks += text.length
            from = tag.range.last + 1
        }
        text.append(decodeEntities(body.substring(from)))
        return ChapterText(text.toString(), breaks.filter { it in 1 until text.length })
    }

    internal fun fold(text: String): FoldedText {
        val out = StringBuilder(text.length)
        val map = ArrayList<Int>(text.length)
        var lastWasSpace = true
        text.forEachIndexed { index, char ->
            if (char.isWhitespace()) {
                if (!lastWasSpace) {
                    out.append(' ')
                    map += index
                    lastWasSpace = true
                }
                return@forEachIndexed
            }
            Normalizer.normalize(char.lowercaseChar().toString(), Normalizer.Form.NFD).forEach { part ->
                if (part !in COMBINING_ACCENTS) {
                    out.append(part)
                    map += index
                }
            }
            lastWasSpace = false
        }
        return FoldedText(out.toString(), map.toIntArray())
    }

    private fun decodeEntities(text: String): String =
        ENTITY.replace(text) { match ->
            val name = match.groupValues[1]
            when {
                name.startsWith("#x", ignoreCase = true) ->
                    name.drop(2).toIntOrNull(16)?.let(::codePointString)
                name.startsWith("#") -> name.drop(1).toIntOrNull()?.let(::codePointString)
                else -> NAMED_ENTITIES[name]
            } ?: match.value
        }

    private fun codePointString(codePoint: Int): String? =
        runCatching { String(Character.toChars(codePoint)) }.getOrNull()

    private fun oneLine(text: String): String = text.replace(WHITESPACE, " ")

    private const val SNIPPET_CONTEXT = 48
    private val COMBINING_ACCENTS = '\u0300'..'\u036F'
    private val WHITESPACE = Regex("""\s+""")
    private val BODY = Regex("""(?is)<body\b[^>]*>(.*?)</body>""")
    private val INVISIBLE_ELEMENTS = Regex("""(?is)<(script|style)\b[^>]*>.*?</\1>""")
    private val COMMENTS = Regex("""(?s)<!--.*?-->""")
    private val TAG = Regex("""<[^>]*>""")
    private val BLOCK_TAG = Regex(
        """(?i)^</?(p|div|h[1-6]|li|ul|ol|dl|dt|dd|br|hr|blockquote|pre|tr|td|th|table|section|article|aside|header|footer|figure|figcaption|nav)\b""",
    )
    private val ENTITY = Regex("""&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});""")
    private val NAMED_ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
        "mdash" to "—", "ndash" to "–", "hellip" to "…", "lsquo" to "‘", "rsquo" to "’",
        "ldquo" to "“", "rdquo" to "”",
    )
}

/** A chapter's visible text and the offsets where its block elements break. */
data class ChapterText(val text: String, val blockBreaks: List<Int>)

/** Folded text plus, for each of its characters, the index of the raw character it came from. */
internal class FoldedText(val text: String, val rawIndex: IntArray)
