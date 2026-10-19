package com.forgeandfable.domain.epub

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Original, generated EPUB fixtures: no provider account or third-party book is needed. */
class EpubChapterPathRegressionTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun `ordinary downloaded epub exposes its chapter and extracted resources`() = runBlocking {
        val result = parseChapter("Text/chapter.xhtml", "Text/chapter.xhtml")

        assertEquals("OEBPS/Text/chapter.xhtml", result.chapters.single().href)
        assertEquals("A Small Journey", result.chapters.single().title)
        assertTrue(File(result.resourceDirectory, result.chapters.single().href).isFile)
    }

    @Test
    fun `literal plus in chapter href is not decoded as a space`() = runBlocking {
        val result = parseChapter("Text/chapter+one.xhtml", "Text/chapter+one.xhtml")

        assertEquals("OEBPS/Text/chapter+one.xhtml", result.chapters.single().href)
    }

    @Test
    fun `percent encoded plus spaces and unicode still resolve`() = runBlocking {
        val result = parseChapter(
            "Text/chapter%2Bone%20caf%C3%A9.xhtml",
            "Text/chapter+one café.xhtml",
        )

        assertEquals("OEBPS/Text/chapter+one café.xhtml", result.chapters.single().href)
    }

    @Test
    fun `plus and space chapters remain distinct`() = runBlocking {
        val result = parseChapter(
            href = "Text/chapter+one.xhtml",
            entryPath = "Text/chapter+one.xhtml",
            extraEntries = mapOf("OEBPS/Text/chapter one.xhtml" to chapter("Wrong Chapter")),
        )

        assertEquals("A Small Journey", result.chapters.single().title)
        assertEquals("OEBPS/Text/chapter+one.xhtml", result.chapters.single().href)
    }

    private suspend fun parseChapter(
        href: String,
        entryPath: String,
        extraEntries: Map<String, String> = emptyMap(),
    ): EpubParseResult.Success {
        val file = temporaryFolder.newFile("downloaded-book.epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            val mimetype = "application/epub+zip".toByteArray()
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetype.size.toLong()
                compressedSize = size
                crc = CRC32().apply { update(mimetype) }.value
            })
            zip.write(mimetype)
            zip.closeEntry()
            val extraManifestItems = extraEntries.keys.mapIndexed { index, path ->
                val resourceHref = path.removePrefix("OEBPS/").replace(" ", "%20")
                """<item id="extra-$index" href="$resourceHref" media-type="application/xhtml+xml"/>"""
            }.joinToString("\n")
            val entries = linkedMapOf(
                "META-INF/container.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles><rootfile full-path="OEBPS/package.opf" media-type="application/oebps-package+xml"/></rootfiles>
                    </container>
                """.trimIndent(),
                "OEBPS/package.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="book-id">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:identifier id="book-id">urn:uuid:885352a8-a14d-42a7-aa28-8c89f548ed53</dc:identifier>
                        <dc:title>A Small Journey</dc:title><dc:language>en</dc:language>
                        <meta property="dcterms:modified">2026-10-01T00:00:00Z</meta>
                      </metadata>
                      <manifest>
                        <item id="chapter" href="$href" media-type="application/xhtml+xml"/>
                        <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        $extraManifestItems
                      </manifest>
                      <spine><itemref idref="chapter"/></spine>
                    </package>
                """.trimIndent(),
                "OEBPS/nav.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <head><title>Contents</title></head><body>
                        <nav epub:type="toc"><h1>Contents</h1><ol><li><a href="$href">A Small Journey</a></li></ol></nav>
                      </body>
                    </html>
                """.trimIndent(),
                "OEBPS/$entryPath" to chapter("A Small Journey"),
            ) + extraEntries
            entries.forEach { (path, text) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        val result = EpubLibParser().parse(file.absolutePath)
        assertTrue("Expected readable fixture, got $result", result is EpubParseResult.Success)
        return result as EpubParseResult.Success
    }

    private fun chapter(title: String): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml">
          <head><title>$title</title></head>
          <body><h1>$title</h1><p>The lantern lit a quiet path through the garden.</p></body>
        </html>
    """.trimIndent()
}
