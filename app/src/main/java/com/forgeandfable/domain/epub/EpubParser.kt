package com.forgeandfable.domain.epub

interface EpubParser {
    suspend fun parse(filePath: String): EpubParseResult
}

/**
 * Book-level metadata read from the file itself: an EPUB's package document,
 * a Kindle file's EXTH header or a PDF's document info. Any field may be missing.
 */
data class EpubBookInfo(
    val title: String?,
    val author: String?,
    /** The embedded cover image, when the file names one. */
    val cover: ByteArray? = null,
)

sealed class EpubParseResult {
    data class Success(
        val chapters: List<EpubChapter>,
        val resourceBaseUrl: String,
        val resourceDirectory: String,
        val isFixedLayout: Boolean = false,
        val isRightToLeft: Boolean = false,
        /** The book's own table of contents; empty when the source has none (MOBI). */
        val toc: List<EpubTocEntry> = emptyList(),
    ) : EpubParseResult()

    data class Error(
        val message: String,
    ) : EpubParseResult()
}

data class EpubChapter(
    val index: Int,
    val title: String,
    val href: String,
    val html: String,
)

/**
 * One table-of-contents line, flattened from the book's nested contents.
 * [chapterIndex] is a position in [EpubParseResult.Success.chapters];
 * [fragment] is the anchor inside that chapter, if the entry points at one.
 */
data class EpubTocEntry(
    val title: String,
    val chapterIndex: Int,
    val fragment: String? = null,
    val depth: Int = 0,
)

/** Spine order as a table of contents, for books whose own contents are missing or unreadable. */
fun spineToc(chapters: List<EpubChapter>): List<EpubTocEntry> =
    chapters.mapIndexed { position, chapter ->
        EpubTocEntry(
            title = chapter.title.replace(Regex("""\s+"""), " ").trim().ifBlank { "Chapter ${position + 1}" },
            chapterIndex = position,
        )
    }
