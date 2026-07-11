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

    @Test
    fun sanitizeKeepsOnlyReadableBodyContent() {
        val sanitized = sanitizeEpubHtml(
            """
            <?xml version="1.0"?>
            <!DOCTYPE html>
            <html><head><title>Title</title><base href="https://evil.invalid/"></head>
            <body><h1>Chapter</h1><p onclick="steal()">Text</p><script>steal()</script></body></html>
            """.trimIndent(),
        )

        assertEquals("<h1>Chapter</h1><p>Text</p>", sanitized)
    }
}
