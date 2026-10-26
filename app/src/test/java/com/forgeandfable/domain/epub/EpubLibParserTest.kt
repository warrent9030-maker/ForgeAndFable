package com.forgeandfable.domain.epub

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubLibParserTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun parseReadsSpineChaptersInOrder() = runBlocking {
        val file = createEpub(
            "book.epub",
            chapters = listOf(
                "chapters/one.xhtml" to "<html><head><title>Ignored</title></head><body><h1>One</h1><p>Hello</p></body></html>",
                "chapters/two.xhtml" to "<html><body><h2>Two</h2><p>World</p><img src=\"../images/pic.png\" /></body></html>",
            ),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        val success = result as EpubParseResult.Success
        assertEquals(listOf("One", "Two"), success.chapters.map { it.title })
        assertTrue(success.resourceBaseUrl.startsWith("file:"))
        assertTrue(File(success.resourceDirectory, "OEBPS/images/pic.png").exists())
    }

    @Test
    fun parseAllowsHarmlessExternalDocTypeWithoutLoadingIt() = runBlocking {
        val file = createEpub(
            "doctype.epub",
            chapters = listOf(
                "chapters/one.xhtml" to "<!DOCTYPE html><html><body><h1>One</h1></body></html>",
            ),
            containerDoctype = "<!DOCTYPE container SYSTEM \"https://example.invalid/container.dtd\">",
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        assertEquals(
            listOf("One"),
            (result as EpubParseResult.Success).chapters.map { it.title },
        )
    }

    @Test
    fun parseRejectsEntityDeclarations() = runBlocking {
        val file = createEpub(
            "entity.epub",
            chapters = listOf(
                "chapters/one.xhtml" to "<html><body><h1>One</h1></body></html>",
            ),
            containerDoctype = "<!DOCTYPE container [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>",
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Error)
        assertTrue(
            (result as EpubParseResult.Error).message.contains("unsafe", ignoreCase = true),
        )
    }

    @Test
    fun parseRejectsDrmProtectedEpub() = runBlocking {
        val file = createEpub(
            "drm.epub",
            chapters = listOf("chapter.xhtml" to "<html><body><p>Locked</p></body></html>"),
            encrypted = true,
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Error)
        assertTrue((result as EpubParseResult.Error).message.contains("DRM", ignoreCase = true))
    }

    @Test
    fun pathContainmentRejectsSiblingWithMatchingStringPrefix() {
        val root = Path.of("/tmp/epub/book-123")
        val sibling = Path.of("/tmp/epub/book-123-evil/payload")

        assertTrue(!isPathInside(root, sibling))
    }

    @Test
    fun parseRejectsOversizedChapter() = runBlocking {
        val oversizedHtml = "<html><body>" + "x".repeat(10 * 1024 * 1024) + "</body></html>"
        val file = createEpub(
            "oversized.epub",
            chapters = listOf("chapter.xhtml" to oversizedHtml),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Error)
        val message = (result as EpubParseResult.Error).message
        assertTrue(
            message.contains("size", ignoreCase = true) ||
                message.contains("compression", ignoreCase = true),
        )
    }

    @Test
    fun parseReadsEpub3NavWithNestingAndFragments() = runBlocking {
        val file = createEpub(
            "nav.epub",
            chapters = listOf(
                "text/one.xhtml" to "<html><body><h1>One</h1></body></html>",
                "text/two.xhtml" to "<html><body><h1>Two</h1><h2 id=\"part-b\">B</h2></body></html>",
            ),
            extraManifest = """<item id="nav" href="nav/toc.xhtml" properties="nav" media-type="application/xhtml+xml"/>""",
            extraFiles = listOf(
                "nav/toc.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                    <body>
                      <nav epub:type="landmarks"><ol><li><a href="../text/two.xhtml">Wrong list</a></li></ol></nav>
                      <nav epub:type="toc"><ol>
                        <li><a href="../text/one.xhtml">  The
                            Beginning </a></li>
                        <li><span>Part Two</span><ol>
                          <li><a href="../text/two.xhtml">Two</a></li>
                          <li><a href="../text/two.xhtml#part-b">Section B</a></li>
                          <li><a href="../text/missing.xhtml">Not in spine</a></li>
                        </ol></li>
                      </ol></nav>
                    </body></html>
                """.trimIndent(),
            ),
        )

        val toc = (EpubLibParser().parse(file.absolutePath) as EpubParseResult.Success).toc

        assertEquals(
            listOf(
                EpubTocEntry("The Beginning", chapterIndex = 0, fragment = null, depth = 0),
                EpubTocEntry("Part Two", chapterIndex = 1, fragment = null, depth = 0),
                EpubTocEntry("Two", chapterIndex = 1, fragment = null, depth = 1),
                EpubTocEntry("Section B", chapterIndex = 1, fragment = "part-b", depth = 1),
            ),
            toc,
        )
    }

    @Test
    fun parseFallsBackToEpub2Ncx() = runBlocking {
        val file = createEpub(
            "ncx.epub",
            chapters = listOf(
                "one.xhtml" to "<html><body><h1>One</h1></body></html>",
                "two.xhtml" to "<html><body><h1>Two</h1></body></html>",
            ),
            extraManifest = """<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""",
            spineAttributes = """toc="ncx"""",
            extraFiles = listOf(
                "toc.ncx" to """
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><navMap>
                      <navPoint id="p1" playOrder="1"><navLabel><text>Chapter One</text></navLabel><content src="one.xhtml"/>
                        <navPoint id="p1a" playOrder="2"><navLabel><text>A Scene</text></navLabel><content src="one.xhtml#scene"/></navPoint>
                      </navPoint>
                      <navPoint id="p2" playOrder="3"><navLabel><text>Chapter Two</text></navLabel><content src="two.xhtml"/></navPoint>
                    </navMap></ncx>
                """.trimIndent(),
            ),
        )

        val toc = (EpubLibParser().parse(file.absolutePath) as EpubParseResult.Success).toc

        assertEquals(
            listOf(
                EpubTocEntry("Chapter One", 0, null, 0),
                EpubTocEntry("A Scene", 0, "scene", 1),
                EpubTocEntry("Chapter Two", 1, null, 0),
            ),
            toc,
        )
    }

    @Test
    fun unreadableNavFallsBackToNcx() = runBlocking {
        val file = createEpub(
            "badnav.epub",
            chapters = listOf("one.xhtml" to "<html><body><h1>One</h1></body></html>"),
            extraManifest = """
                <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
            """.trimIndent(),
            extraFiles = listOf(
                // An HTML entity XML does not know makes the nav unparseable.
                "nav.xhtml" to "<html><body><nav><ol><li><a href=\"one.xhtml\">One&nbsp;</a></li></ol></nav></body></html>",
                "toc.ncx" to "<ncx><navMap><navPoint><navLabel><text>From NCX</text></navLabel><content src=\"one.xhtml\"/></navPoint></navMap></ncx>",
            ),
        )

        val toc = (EpubLibParser().parse(file.absolutePath) as EpubParseResult.Success).toc

        assertEquals(listOf(EpubTocEntry("From NCX", 0)), toc)
    }

    @Test
    fun bookWithoutContentsUsesSpineOrder() = runBlocking {
        val file = createEpub(
            "plain.epub",
            chapters = listOf(
                "one.xhtml" to "<html><body><h1>CHAPTER I.\n  Down the Rabbit-Hole</h1></body></html>",
                "two.xhtml" to "<html><body><p>No heading</p></body></html>",
            ),
        )

        val toc = (EpubLibParser().parse(file.absolutePath) as EpubParseResult.Success).toc

        assertEquals(
            listOf(
                EpubTocEntry("CHAPTER I. Down the Rabbit-Hole", 0),
                EpubTocEntry("Chapter 2", 1),
            ),
            toc,
        )
    }

    private fun createEpub(
        name: String,
        chapters: List<Pair<String, String>>,
        encrypted: Boolean = false,
        containerDoctype: String = "",
        extraManifest: String = "",
        extraFiles: List<Pair<String, String>> = emptyList(),
        spineAttributes: String = "",
    ): File {
        val file = temp.newFile(name)
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putText(
                "META-INF/container.xml",
                """
                <?xml version="1.0"?>
                $containerDoctype
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent(),
            )
            if (encrypted) {
                zip.putText("META-INF/encryption.xml", "<encryption/>")
            }
            val manifestItems = chapters.mapIndexed { index, (href, _) ->
                """<item id="c$index" href="$href" media-type="application/xhtml+xml"/>"""
            }.joinToString("\n")
            val spineItems = chapters.indices.joinToString("\n") { index ->
                """<itemref idref="c$index"/>"""
            }
            zip.putText(
                "OEBPS/content.opf",
                """
                <?xml version="1.0"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <manifest>
                    $manifestItems
                    <item id="pic" href="images/pic.png" media-type="image/png"/>
                    $extraManifest
                  </manifest>
                  <spine $spineAttributes>
                    $spineItems
                  </spine>
                </package>
                """.trimIndent(),
            )
            chapters.forEach { (href, html) -> zip.putText("OEBPS/$href", html) }
            extraFiles.forEach { (href, content) -> zip.putText("OEBPS/$href", content) }
            zip.putText("OEBPS/images/pic.png", "not-really-a-png")
        }
        return file
    }

    private fun ZipOutputStream.putText(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray())
        closeEntry()
    }
}
