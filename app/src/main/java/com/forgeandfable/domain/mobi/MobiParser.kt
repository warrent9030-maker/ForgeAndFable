package com.forgeandfable.domain.mobi

import com.forgeandfable.domain.epub.EpubParseResult

interface MobiParser {
    suspend fun parse(filePath: String): EpubParseResult
}
