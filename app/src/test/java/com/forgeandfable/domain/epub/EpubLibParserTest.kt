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

    private fun createEpub(
        name: String,
        chapters: List<Pair<String, String>>,
        encrypted: Boolean = false,
        containerDoctype: String = "",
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
                  </manifest>
                  <spine>
                    $spineItems
                  </spine>
                </package>
                """.trimIndent(),
            )
            chapters.forEach { (href, html) -> zip.putText("OEBPS/$href", html) }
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
