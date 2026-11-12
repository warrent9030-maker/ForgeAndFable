package com.forgeandfable.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class EpubWebViewTest {
    @Test
    fun resourceRootAcceptsADirectoryInsideAppStorage() {
        val files = Files.createTempDirectory("files").toFile()
        val dir = File(files, ".epub_resources/book").apply { mkdirs() }

        assertEquals(dir.canonicalFile, epubResourceRoot(dir.path, files))
    }

    @Test
    fun resourceRootRefusesADirectoryOutsideAppStorage() {
        val files = Files.createTempDirectory("files").toFile()
        val elsewhere = Files.createTempDirectory("elsewhere").toFile()

        assertNull(epubResourceRoot(elsewhere.path, files))
    }

    @Test
    fun resourceRootRefusesAMissingDirectoryAndAFile() {
        val files = Files.createTempDirectory("files").toFile()
        val file = File(files, "book.epub").apply { writeText("x") }

        assertNull(epubResourceRoot(File(files, "gone").path, files))
        assertNull(epubResourceRoot(file.path, files))
    }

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
