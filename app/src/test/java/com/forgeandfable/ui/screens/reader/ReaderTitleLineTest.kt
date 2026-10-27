package com.forgeandfable.ui.screens.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTitleLineTest {
    @Test
    fun lineBreaksInAChapterTitleBecomeOneLine() {
        assertEquals("CHAPTER II. · The Pool of Tears", readerTitleLine("CHAPTER II.\nThe Pool of Tears"))
        assertEquals("CHAPTER II. · The Pool of Tears", readerTitleLine("  CHAPTER II.\r\n\n   The Pool   of\tTears "))
    }

    @Test
    fun singleLineTitlesAreUnchanged() {
        assertEquals("Chapter one", readerTitleLine("Chapter one"))
        assertEquals("", readerTitleLine(""))
    }
}
