package com.forgeandfable.domain.epub

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Path
import java.security.MessageDigest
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
        val file = createEncryptedEpub(
            name = "drm.epub",
            encryption = encryptedData(AES_128_CBC, "OEBPS/chapters/one.xhtml"),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Error)
        assertTrue((result as EpubParseResult.Error).message.contains("DRM", ignoreCase = true))
    }

    @Test
    fun parseRejectsReadiumLcpProtectedEpub() = runBlocking {
        val file = createEncryptedEpub(
            name = "lcp.epub",
            encryption = encryptedData(LCP_AES_256_GCM, "OEBPS/chapters/one.xhtml"),
        )

        val message = (EpubLibParser().parse(file.absolutePath) as EpubParseResult.Error).message

        assertTrue(message, message.contains("LCP", ignoreCase = true))
    }

    @Test
    fun parseOpensEpubThatOnlyObfuscatesItsFontsWithIdpfAlgorithm() = runBlocking {
        val identifier = "urn:uuid:0F1E2D3C-4B5A-6978-8796-A5B4C3D2E1F0"
        val file = createEncryptedEpub(
            name = "idpf-fonts.epub",
            identifier = identifier,
            encryption = encryptedData(IDPF_FONT_ALGORITHM, "OEBPS/fonts/book.ttf"),
            font = obfuscate(TEST_FONT, idpfKey(identifier), IDPF_XOR_BYTES),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        assertEquals(
            listOf("One"),
            (result as EpubParseResult.Success).chapters.map { it.title },
        )
        // The extracted font is the publisher's original file again, so the
        // book's own faces render instead of a blank page of tofu.
        assertArrayEquals(
            TEST_FONT,
            File(result.resourceDirectory, "OEBPS/fonts/book.ttf").readBytes(),
        )
    }

    @Test
    fun parseOpensEpubThatOnlyObfuscatesItsFontsWithAdobeAlgorithm() = runBlocking {
        val identifier = "urn:uuid:0F1E2D3C-4B5A-6978-8796-A5B4C3D2E1F0"
        val file = createEncryptedEpub(
            name = "adobe-fonts.epub",
            identifier = identifier,
            encryption = encryptedData(ADOBE_FONT_ALGORITHM, "OEBPS/fonts/book.ttf"),
            font = obfuscate(TEST_FONT, adobeKey(identifier), ADOBE_XOR_BYTES),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        assertArrayEquals(
            TEST_FONT,
            File((result as EpubParseResult.Success).resourceDirectory, "OEBPS/fonts/book.ttf").readBytes(),
        )
    }

    @Test
    fun fontObfuscationThatCannotBeReversedStillOpensInSystemFonts() = runBlocking {
        val identifier = "urn:uuid:0F1E2D3C-4B5A-6978-8796-A5B4C3D2E1F0"
        val file = createEncryptedEpub(
            name = "wrong-key.epub",
            identifier = identifier,
            encryption = encryptedData(IDPF_FONT_ALGORITHM, "OEBPS/fonts/book.ttf"),
            // Obfuscated with a different book's key, so the recovered bytes are not a font.
            font = obfuscate(TEST_FONT, idpfKey("urn:uuid:another-book"), IDPF_XOR_BYTES),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        assertTrue(
            !File((result as EpubParseResult.Success).resourceDirectory, "OEBPS/fonts/book.ttf").exists(),
        )
    }

    @Test
    fun deobfuscatesARealObfuscatedFontFile() = runBlocking {
        val realFont = File("src/main/assets/fonts/literata_regular.ttf")
        assumeTrue("bundled font not present", realFont.exists())
        val plaintext = realFont.readBytes()
        val identifier = "urn:uuid:0F1E2D3C-4B5A-6978-8796-A5B4C3D2E1F0"
        val file = createEncryptedEpub(
            name = "real-font.epub",
            identifier = identifier,
            encryption = encryptedData(IDPF_FONT_ALGORITHM, "OEBPS/fonts/book.ttf"),
            font = obfuscate(plaintext, idpfKey(identifier), IDPF_XOR_BYTES),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        assertArrayEquals(
            plaintext,
            File((result as EpubParseResult.Success).resourceDirectory, "OEBPS/fonts/book.ttf").readBytes(),
        )
    }

    @Test
    fun parseRejectsFontAlgorithmAppliedToABookDocument() = runBlocking {
        val file = createEncryptedEpub(
            name = "fake-font.epub",
            encryption = encryptedData(IDPF_FONT_ALGORITHM, "OEBPS/chapters/one.xhtml"),
        )

        val message = (EpubLibParser().parse(file.absolutePath) as EpubParseResult.Error).message

        assertTrue(message, message.contains("DRM", ignoreCase = true))
    }

    @Test
    fun parseResolvesLiteralPlusInChapterPath() = runBlocking {
        val file = createEpub(
            "plus.epub",
            chapters = listOf(
                "Text/chapter+one.xhtml" to "<html><body><h1>Plus One</h1><p>Literal plus</p></body></html>",
            ),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        val chapter = (result as EpubParseResult.Success).chapters.single()
        assertEquals("OEBPS/Text/chapter+one.xhtml", chapter.href)
        assertEquals("Plus One", chapter.title)
        assertTrue(chapter.html.contains("Literal plus"))
    }

    @Test
    fun parseDecodesPercentEncodedChapterPath() = runBlocking {
        val file = createEpub(
            "encoded.epub",
            chapters = listOf(
                "Text/chapter+one café.xhtml" to "<html><body><h1>Café</h1><p>Encoded</p></body></html>",
            ),
            manifestHrefOverrides = mapOf(
                "Text/chapter+one café.xhtml" to "Text/chapter%2Bone%20caf%C3%A9.xhtml",
            ),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        val chapter = (result as EpubParseResult.Success).chapters.single()
        assertEquals("OEBPS/Text/chapter+one café.xhtml", chapter.href)
        assertEquals("Café", chapter.title)
        assertTrue(chapter.html.contains("Encoded"))
    }

    @Test
    fun parseKeepsLiteralPlusAndSpaceChaptersDistinct() = runBlocking {
        val file = createEpub(
            "distinct.epub",
            chapters = listOf(
                "Text/chapter+one.xhtml" to "<html><body><h1>Plus</h1></body></html>",
                "Text/chapter one.xhtml" to "<html><body><h1>Space</h1></body></html>",
            ),
        )

        val result = EpubLibParser().parse(file.absolutePath)

        assertTrue(result is EpubParseResult.Success)
        val chapters = (result as EpubParseResult.Success).chapters
        assertEquals(
            listOf("OEBPS/Text/chapter+one.xhtml", "OEBPS/Text/chapter one.xhtml"),
            chapters.map { it.href },
        )
        assertEquals(listOf("Plus", "Space"), chapters.map { it.title })
    }

    @Test
    fun resolveEpubPathPreservesLiteralPlusAndDecodesEscapes() {
        assertEquals(
            "OEBPS/Text/chapter+one.xhtml",
            resolveEpubPath("OEBPS/", "Text/chapter+one.xhtml"),
        )
        assertEquals(
            "OEBPS/Text/chapter+one.xhtml",
            resolveEpubPath("OEBPS/", "Text/chapter%2Bone.xhtml"),
        )
        assertEquals(
            "OEBPS/Text/chapter one.xhtml",
            resolveEpubPath("OEBPS/", "Text/chapter%20one.xhtml"),
        )
        assertEquals(
            "OEBPS/Text/chapter+one.xhtml",
            resolveEpubPath("OEBPS/", "Text/chapter+one.xhtml#section-2"),
        )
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
        containerDoctype: String = "",
        extraManifest: String = "",
        extraFiles: List<Pair<String, String>> = emptyList(),
        spineAttributes: String = "",
        manifestHrefOverrides: Map<String, String> = emptyMap(),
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
            val manifestItems = chapters.mapIndexed { index, (href, _) ->
                val manifestHref = manifestHrefOverrides[href] ?: href
                """<item id="c$index" href="$manifestHref" media-type="application/xhtml+xml"/>"""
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

    /**
     * A one-chapter book that declares [encryption] in `META-INF/encryption.xml`,
     * optionally carrying a font at the path that metadata points at.
     */
    private fun createEncryptedEpub(
        name: String,
        encryption: String,
        identifier: String = "urn:uuid:3C2B1A09-8F7E-6D5C-4B3A-2918F7E6D5C4",
        font: ByteArray? = null,
    ): File {
        val file = temp.newFile(name)
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putText(
                "META-INF/container.xml",
                """
                <?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent(),
            )
            zip.putText(
                "META-INF/encryption.xml",
                """
                <?xml version="1.0"?>
                <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
                            xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
                  $encryption
                </encryption>
                """.trimIndent(),
            )
            zip.putText(
                "OEBPS/content.opf",
                """
                <?xml version="1.0"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="BookId">$identifier</dc:identifier>
                    <dc:title>Obfuscated</dc:title>
                  </metadata>
                  <manifest>
                    <item id="c0" href="chapters/one.xhtml" media-type="application/xhtml+xml"/>
                    <item id="font" href="fonts/book.ttf" media-type="font/ttf"/>
                  </manifest>
                  <spine>
                    <itemref idref="c0"/>
                  </spine>
                </package>
                """.trimIndent(),
            )
            zip.putText(
                "OEBPS/chapters/one.xhtml",
                "<html><body><h1>One</h1><p>Readable text</p></body></html>",
            )
            zip.putBytes("OEBPS/fonts/book.ttf", font ?: TEST_FONT)
        }
        return file
    }

    private fun encryptedData(algorithm: String, uri: String): String =
        """
        <enc:EncryptedData>
          <enc:EncryptionMethod Algorithm="$algorithm"/>
          <enc:CipherData>
            <enc:CipherReference URI="$uri"/>
          </enc:CipherData>
        </enc:EncryptedData>
        """.trimIndent()

    private fun ZipOutputStream.putBytes(path: String, content: ByteArray) {
        putNextEntry(ZipEntry(path))
        write(content)
        closeEntry()
    }

    private fun idpfKey(identifier: String): ByteArray =
        MessageDigest.getInstance("SHA-1").digest(identifier.filterNot { it.isWhitespace() }.toByteArray())

    private fun adobeKey(identifier: String): ByteArray {
        val hex = identifier.removePrefix("urn:uuid:").replace("-", "")
        return ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private fun obfuscate(font: ByteArray, key: ByteArray, bytes: Int): ByteArray =
        font.copyOf().also { out ->
            for (index in 0 until minOf(bytes, out.size)) {
                out[index] = (out[index].toInt() xor key[index % key.size].toInt()).toByte()
            }
        }

    private companion object {
        /** A TrueType file head, which is what a correctly de-obfuscated font starts with. */
        val TEST_FONT = byteArrayOf(0, 1, 0, 0) + ByteArray(2048) { index -> (index % 251).toByte() }
        const val IDPF_FONT_ALGORITHM = "http://www.idpf.org/2008/embedding"
        const val ADOBE_FONT_ALGORITHM = "http://ns.adobe.com/pdf/enc#RC"
        const val AES_128_CBC = "http://www.w3.org/2001/04/xmlenc#aes128-cbc"
        const val LCP_AES_256_GCM = "http://www.w3.org/2009/xmlenc11#aes256-gcm"
        const val IDPF_XOR_BYTES = 1040
        const val ADOBE_XOR_BYTES = 1024
    }
}
