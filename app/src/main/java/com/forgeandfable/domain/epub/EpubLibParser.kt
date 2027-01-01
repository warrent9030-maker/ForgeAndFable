package com.forgeandfable.domain.epub

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xml.sax.SAXException
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipFile
import java.util.zip.ZipException
import javax.inject.Inject
import javax.inject.Singleton
import com.forgeandfable.domain.xml.SafeXml
import javax.xml.parsers.ParserConfigurationException

@Singleton
class EpubLibParser @Inject constructor() : EpubParser {
    override suspend fun parse(filePath: String): EpubParseResult = withContext(Dispatchers.IO) {
        runCatching { parseBlocking(File(filePath)) }
            .getOrElse { error ->
                EpubParseResult.Error(userFacingParseError(error))
            }
    }

    /**
     * Title and author from the package document's Dublin Core metadata, or
     * null when [file] is not a readable EPUB. Reads only container.xml and
     * the OPF, so it is cheap enough to run on import.
     */
    fun readBookInfo(file: File): EpubBookInfo? = runCatching {
        ZipFile(file).use { zip ->
            val containerEntry = zip.getEntry("META-INF/container.xml") ?: return null
            val opfPath = zip.getInputStream(containerEntry).use(::parseXml)
                .allElements("rootfile")
                .firstOrNull()
                ?.getAttribute("full-path")
                ?.takeIf { it.isNotBlank() }
                ?: return null
            val opfEntry = zip.getEntry(opfPath) ?: return null
            val opfDoc = zip.getInputStream(opfEntry).use(::parseXml)
            val dublinCore = { localName: String ->
                opfDoc.allElements(localName).filter { it.namespaceURI == DUBLIN_CORE_NS }
            }
            val title = dublinCore("title").firstNotNullOfOrNull { it.textContent.collapsedOrNull() }
            val creators = dublinCore("creator")
            // EPUB 2 marks authors with opf:role="aut"; prefer them over editors
            // and illustrators when the role is given.
            val authors = creators.filter { it.getAttributeNS(OPF_NS, "role").equals("aut", ignoreCase = true) }
                .ifEmpty { creators }
                .mapNotNull { it.textContent.collapsedOrNull() }
                .distinct()
            EpubBookInfo(
                title = title,
                author = authors.joinToString(", ").ifBlank { null },
                cover = coverImage(zip, opfDoc, opfPath),
            )
        }
    }.getOrNull()

    /** EPUB 3 marks the cover with properties="cover-image"; EPUB 2 names it in <meta name="cover">. */
    private fun coverImage(zip: ZipFile, opfDoc: Document, opfPath: String): ByteArray? = runCatching {
        val items = opfDoc.allElements("item")
        val coverId = opfDoc.allElements("meta")
            .firstOrNull { it.getAttribute("name") == "cover" }
            ?.getAttribute("content")
            ?.takeIf { it.isNotBlank() }
        val item = items.firstOrNull { "cover-image" in it.getAttribute("properties").split(' ') }
            ?: items.firstOrNull { it.getAttribute("id") == coverId }
            ?: return null
        if (!item.getAttribute("media-type").startsWith("image/")) return null
        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "").let { if (it.isBlank()) "" else "$it/" }
        val entry = zip.getEntry(resolveEpubPath(opfDir, item.getAttribute("href"))) ?: return null
        zip.getInputStream(entry).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (out.size() <= MAX_COVER_BYTES) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }.takeIf { it.size in 1..MAX_COVER_BYTES }
    }.getOrNull()

    private fun String.collapsedOrNull(): String? =
        replace(WHITESPACE_RUN, " ").trim().takeIf { it.isNotEmpty() }

    private fun parseBlocking(file: File): EpubParseResult {
        if (!file.exists()) return EpubParseResult.Error("EPUB file was not found.")
        if (!file.isFile) return EpubParseResult.Error("EPUB path is not a file.")

        ZipFile(file).use { zip ->
            val containerEntry = zip.getEntry("META-INF/container.xml")
                ?: return EpubParseResult.Error("EPUB is missing container metadata.")
            val containerDoc = zip.getInputStream(containerEntry).use(::parseXml)
            val opfPath = containerDoc.allElements("rootfile")
                .firstOrNull()
                ?.getAttribute("full-path")
                ?.takeIf { it.isNotBlank() }
                ?: return EpubParseResult.Error("EPUB is missing its package document.")

            val opfEntry = zip.getEntry(opfPath)
                ?: return EpubParseResult.Error("EPUB package document could not be found.")
            val opfDoc = zip.getInputStream(opfEntry).use(::parseXml)
            val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
                .let { if (it.isBlank()) "" else "$it/" }

            val manifest = opfDoc.allElements("item").associateBy { it.getAttribute("id") }
            // Font obfuscation writes META-INF/encryption.xml for books that carry
            // no DRM at all, so the file is read rather than treated as a verdict.
            val protection = readProtection(zip, opfDoc, opfDir)
            if (protection is EpubProtection.Protected) {
                return EpubParseResult.Error(protection.message)
            }
            val spineElement = opfDoc.allElements("spine").firstOrNull()
            val isRightToLeft = spineElement
                ?.getAttribute("page-progression-direction")
                ?.equals("rtl", ignoreCase = true) == true
            val isFixedLayout = opfDoc.allElements("meta").any { meta ->
                meta.getAttribute("property").equals("rendition:layout", ignoreCase = true) &&
                    meta.textContent.trim().equals("pre-paginated", ignoreCase = true)
            }
            if (isFixedLayout) {
                return EpubParseResult.Error("Fixed-layout EPUB files are not supported yet.")
            }

            val resourceDir = resourceDirectoryFor(file).apply {
                deleteRecursively()
                mkdirs()
            }
            try {
                extractResources(zip, resourceDir)
            } catch (error: Exception) {
                resourceDir.deleteRecursively()
                throw error
            }
            if (protection is EpubProtection.ObfuscatedFonts) {
                protectFonts(protection.fonts, resourceDir)
            }
            val resourceBase = File(resourceDir, opfDir).apply { mkdirs() }.toURI().toString()

            val chapters = opfDoc.allElements("itemref")
                .mapNotNull { itemref -> manifest[itemref.getAttribute("idref")] }
                .mapIndexedNotNull { index, item ->
                    val href = item.getAttribute("href").takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                    val entryPath = resolveEpubPath(opfDir, href)
                    val entry = zip.getEntry(entryPath) ?: return@mapIndexedNotNull null
                    val html = zip.getInputStream(entry).use { input ->
                        input.readBytesLimited(MAX_CHAPTER_BYTES, "EPUB chapter")
                            .toString(StandardCharsets.UTF_8)
                    }
                    EpubChapter(
                        index = index,
                        title = extractTitle(html).ifBlank { "Chapter ${index + 1}" },
                        href = entryPath,
                        html = html,
                    )
                }

            if (chapters.isEmpty()) {
                return EpubParseResult.Error("EPUB contains no readable chapters.")
            }

            val chapterByPath = buildMap {
                chapters.forEachIndexed { position, chapter -> putIfAbsent(chapter.href, position) }
            }
            return EpubParseResult.Success(
                chapters = chapters,
                resourceBaseUrl = resourceBase,
                resourceDirectory = resourceDir.absolutePath,
                isRightToLeft = isRightToLeft,
                toc = readToc(zip, opfDir, manifest, spineElement, chapterByPath)
                    .ifEmpty { spineToc(chapters) },
            )
        }
    }

    /** Reads `META-INF/encryption.xml`, if the container has one. */
    private fun readProtection(zip: ZipFile, opfDoc: Document, opfDir: String): EpubProtection {
        val entry = zip.getEntry(EpubEncryption.ENCRYPTION_PATH) ?: return EpubProtection.None
        val document = zip.getInputStream(entry).use(::parseXml)
        return EpubEncryption.inspect(
            document = document,
            fontPaths = fontPaths(zip, opfDoc, opfDir),
            identifier = uniqueIdentifier(opfDoc),
        )
    }

    /**
     * Reverses the obfuscation on the extracted fonts. A font whose key cannot be
     * derived, or whose bytes do not come out as a font, is deleted: the book's
     * `@font-face` then fails to load and the reader's own font stack applies.
     */
    private fun protectFonts(fonts: List<ObfuscatedFont>, resourceDir: File) {
        fonts.forEach { font ->
            val file = File(resourceDir, font.path)
            if (file.isFile && !EpubEncryption.deobfuscate(file, font)) file.delete()
        }
    }

    /** Every file the container could obfuscate as a font, by zip path. */
    private fun fontPaths(zip: ZipFile, opfDoc: Document, opfDir: String): Set<String> = buildSet {
        opfDoc.allElements("item")
            .filter { it.getAttribute("media-type").startsWith("font/") }
            .mapNotNullTo(this) { item ->
                item.getAttribute("href").takeIf { it.isNotBlank() }?.let { resolveEpubPath(opfDir, it) }
            }
        zip.entries().asSequence()
            .filterNot { it.isDirectory }
            .filter { it.name.substringAfterLast('.', "").lowercase(Locale.US) in FONT_EXTENSIONS }
            .mapTo(this) { it.name }
    }

    /** The identifier font keys are derived from: the one `<package>` names, else the first. */
    private fun uniqueIdentifier(opfDoc: Document): String? {
        val identifiers = opfDoc.allElements("identifier").filter { it.namespaceURI == DUBLIN_CORE_NS }
        val declared = opfDoc.documentElement?.getAttribute("unique-identifier").orEmpty()
        val identified = identifiers.firstOrNull { declared.isNotBlank() && it.getAttribute("id") == declared }
            ?: identifiers.firstOrNull()
        return identified?.textContent?.takeIf { it.isNotBlank() }
    }

    /**
     * The EPUB 3 navigation document, else the EPUB 2 NCX. A contents file that
     * is missing or will not parse is skipped rather than failing the book.
     */
    private fun readToc(
        zip: ZipFile,
        opfDir: String,
        manifest: Map<String, Element>,
        spine: Element?,
        chapterByPath: Map<String, Int>,
    ): List<EpubTocEntry> {
        fun read(item: Element?, parse: (Document, String) -> List<EpubTocEntry>): List<EpubTocEntry> {
            val href = item?.getAttribute("href")?.takeIf { it.isNotBlank() } ?: return emptyList()
            val path = resolveEpubPath(opfDir, href)
            val entry = zip.getEntry(path) ?: return emptyList()
            return runCatching { parse(zip.getInputStream(entry).use(::parseXml), path) }
                .getOrDefault(emptyList())
        }

        val nav = manifest.values.firstOrNull { item ->
            item.getAttribute("properties").split(Regex("""\s+""")).contains("nav")
        }
        read(nav) { doc, path -> EpubTocParser.fromNav(doc, path, chapterByPath) }
            .takeIf { it.isNotEmpty() }
            ?.let { return it }

        val ncx = spine?.getAttribute("toc")?.takeIf { it.isNotBlank() }?.let(manifest::get)
            ?: manifest.values.firstOrNull { it.getAttribute("media-type") == NCX_MEDIA_TYPE }
        return read(ncx) { doc, path -> EpubTocParser.fromNcx(doc, path, chapterByPath) }
    }

    private fun parseXml(input: InputStream): Document {
        val xmlText = input.readBytesLimited(MAX_XML_BYTES, "EPUB XML")
            .toString(StandardCharsets.UTF_8)
            .removePrefix("\uFEFF")
            .trimStart()
        require(!ENTITY_DECLARATION.containsMatchIn(xmlText)) {
            "EPUB XML contains unsafe entity declarations."
        }
        return SafeXml.parse(xmlText)
    }

    private fun userFacingParseError(error: Throwable): String = when (error) {
        is ZipException -> "This file is not a valid EPUB."
        is ParserConfigurationException, is SAXException ->
            "This EPUB contains invalid or unsupported package metadata."
        is IllegalArgumentException -> error.message
            ?.takeIf { it.startsWith("EPUB", ignoreCase = true) }
            ?: "This EPUB could not be opened."
        else -> error.message
            ?.takeIf { it.startsWith("EPUB", ignoreCase = true) }
            ?: "This EPUB could not be opened."
    }

    private fun Document.allElements(localName: String): List<Element> {
        val nodes = getElementsByTagName("*")
        return (0 until nodes.length)
            .mapNotNull { nodes.item(it) as? Element }
            .filter { element ->
                element.localName == localName ||
                    element.nodeName.substringAfter(':') == localName
            }
    }

    private fun extractTitle(html: String): String {
        val h1 = Regex("""(?is)<h[1-6][^>]*>(.*?)</h[1-6]>""")
            .find(html)
            ?.groupValues
            ?.get(1)
        val title = h1 ?: Regex("""(?is)<title[^>]*>(.*?)</title>""")
            .find(html)
            ?.groupValues
            ?.get(1)
        return title
            ?.replace(Regex("""<[^>]+>"""), "")
            ?.replace("&amp;", "&")
            ?.replace("&quot;", "\"")
            ?.trim()
            .orEmpty()
    }

    private fun extractResources(zip: ZipFile, targetDir: File) {
        val root = targetDir.canonicalFile
        val rootPath = root.toPath()
        var entryCount = 0
        var totalBytes = 0L
        zip.entries().asSequence()
            .filterNot { it.isDirectory }
            .forEach { entry ->
                entryCount += 1
                require(entryCount <= MAX_ARCHIVE_ENTRIES) { "EPUB contains too many files" }
                if (entry.size > MAX_ENTRY_BYTES) {
                    error("EPUB entry is too large: ${entry.name}")
                }
                if (
                    entry.size > 0L &&
                    entry.compressedSize > 0L &&
                    entry.size / entry.compressedSize > MAX_COMPRESSION_RATIO
                ) {
                    error("EPUB entry has an unsafe compression ratio: ${entry.name}")
                }

                val target = File(targetDir, entry.name).canonicalFile
                if (!isPathInside(rootPath, target.toPath())) {
                    error("EPUB entry escapes its extraction directory: ${entry.name}")
                }
                target.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var entryBytes = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            require(entryBytes <= MAX_ENTRY_BYTES) {
                                "EPUB entry is too large: ${entry.name}"
                            }
                            require(totalBytes <= MAX_EXPANDED_BYTES) {
                                "EPUB expands beyond the allowed size"
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
    }

    private fun InputStream.readBytesLimited(limit: Long, label: String): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            require(total <= limit) { "$label exceeds the allowed size" }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun resourceDirectoryFor(file: File): File {
        val key = "${file.nameWithoutExtension}-${file.length()}-${file.lastModified()}"
            .lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9._-]+"""), "_")
        val fallbackDir = File(System.getProperty("java.io.tmpdir") ?: ".")
        return File(file.parentFile ?: fallbackDir, ".epub_resources/$key")
    }

    private companion object {
        val ENTITY_DECLARATION = Regex("""(?is)<!\s*ENTITY\b""")
        val WHITESPACE_RUN = Regex("""\s+""")
        const val DUBLIN_CORE_NS = "http://purl.org/dc/elements/1.1/"
        const val OPF_NS = "http://www.idpf.org/2007/opf"
        const val MAX_ARCHIVE_ENTRIES = 10_000
        const val MAX_XML_BYTES = 2L * 1024L * 1024L
        const val MAX_CHAPTER_BYTES = 10L * 1024L * 1024L
        const val MAX_ENTRY_BYTES = 50L * 1024L * 1024L
        const val MAX_EXPANDED_BYTES = 250L * 1024L * 1024L
        const val MAX_COMPRESSION_RATIO = 200L
        const val NCX_MEDIA_TYPE = "application/x-dtbncx+xml"
        val FONT_EXTENSIONS = setOf("ttf", "otf", "ttc", "woff", "woff2")

        /** Same cap as a user-picked cover in ArtworkStore. */
        const val MAX_COVER_BYTES = 8 * 1024 * 1024
    }
}

/** Resolves [href] (fragment dropped) against a zip directory, collapsing `.` and `..`. */
internal fun resolveEpubPath(baseDir: String, href: String): String {
    val encodedPath = href.substringBefore('#').replace("+", "%2B")
    val decoded = URLDecoder.decode(encodedPath, StandardCharsets.UTF_8.name())
    val raw = if (baseDir.isBlank()) decoded else "$baseDir$decoded"
    val parts = raw.split('/').fold(mutableListOf<String>()) { acc, part ->
        when (part) {
            "", "." -> acc
            ".." -> if (acc.isNotEmpty()) acc.removeAt(acc.lastIndex).let { acc } else acc
            else -> acc.apply { add(part) }
        }
    }
    return parts.joinToString("/")
}

internal fun isPathInside(root: java.nio.file.Path, target: java.nio.file.Path): Boolean =
    target.normalize().startsWith(root.normalize())
