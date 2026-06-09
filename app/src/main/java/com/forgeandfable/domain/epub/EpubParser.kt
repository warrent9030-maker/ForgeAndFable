package com.forgeandfable.domain.epub

interface EpubParser {
    suspend fun parse(filePath: String): EpubParseResult
}

sealed class EpubParseResult {
    data class Success(
        val chapters: List<EpubChapter>,
        val resourceBaseUrl: String,
        val resourceDirectory: String,
        val isFixedLayout: Boolean = false,
        val isRightToLeft: Boolean = false,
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
