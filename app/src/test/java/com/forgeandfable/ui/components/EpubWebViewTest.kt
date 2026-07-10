package com.forgeandfable.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class EpubWebViewTest {
    @Test
    fun chapterBasePreservesNestedChapterDirectory() {
        assertEquals(
            "https://appassets.androidplatform.net/epub/OEBPS/chapters/",
            epubChapterBase("OEBPS/chapters/chapter-2.xhtml"),
        )
    }

    @Test
    fun chapterBaseEncodesPathSegments() {
        assertEquals(
            "https://appassets.androidplatform.net/epub/Text%20Files/Part%201/",
            epubChapterBase("Text Files/Part 1/chapter.xhtml"),
        )
    }
}
