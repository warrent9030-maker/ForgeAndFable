package com.forgeandfable.domain.epub

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import javax.xml.parsers.DocumentBuilderFactory

@Singleton
class EpubLibParser @Inject constructor() : EpubParser {
    override suspend fun parse(filePath: String): EpubParseResult = withContext(Dispatchers.IO) {
        runCatching { parseBlocking(File(filePath)) }
            .getOrElse { error ->
                EpubParseResult.Error(error.message ?: "EPUB could not be read")
            }
    }

    private fun parseBlocking(file: File): EpubParseResult {
        if (!file.exists()) return EpubParseResult.Error("EPUB file was not found.")
        if (!file.isFile) return EpubParseResult.Error("EPUB path is not a file.")

        ZipFile(file).use { zip ->
            if (zip.getEntry("META-INF/encryption.xml") != null) {
                return EpubParseResult.Error("DRM-protected EPUB files are not supported.")
            }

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
            val resourceBase = File(resourceDir, opfDir).apply { mkdirs() }.toURI().toString()

            val chapters = opfDoc.allElements("itemref")
                .mapNotNull { itemref -> manifest[itemref.getAttribute("idref")] }
                .mapIndexedNotNull { index, item ->
                    val href = item.getAttribute("href").takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                    val entryPath = resolveZipPath(opfDir, href)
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

            return EpubParseResult.Success(
                chapters = chapters,
                resourceBaseUrl = resourceBase,
                resourceDirectory = resourceDir.absolutePath,
                isRightToLeft = isRightToLeft,
            )
        }
    }

    private fun parseXml(input: java.io.InputStream): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // Audit fix M1: previously `false` here enabled DOCTYPE declarations,
// which allowed user-imported EPUBs to mount a billion-laughs / quadratic
// blowup DoS attack via internal entity expansion. External entities are
// already blocked via the other two setFeature calls; flipping DOCTYPE
// off closes the internal-entity loophole. EPUBs that legitimately need
// an internal DTD subset are vanishingly rare; reject them.
setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        val xml = input.readBytesLimited(MAX_XML_BYTES, "EPUB XML")
            .toString(StandardCharsets.UTF_8)
            .removePrefix("\uFEFF")
            .trimStart()
            .byteInputStream(StandardCharsets.UTF_8)
        return factory.newDocumentBuilder().parse(xml)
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

    private fun resolveZipPath(baseDir: String, href: String): String {
        val decoded = URLDecoder.decode(href.substringBefore('#'), StandardCharsets.UTF_8.name())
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
        const val MAX_ARCHIVE_ENTRIES = 10_000
        const val MAX_XML_BYTES = 2L * 1024L * 1024L
        const val MAX_CHAPTER_BYTES = 10L * 1024L * 1024L
        const val MAX_ENTRY_BYTES = 50L * 1024L * 1024L
        const val MAX_EXPANDED_BYTES = 250L * 1024L * 1024L
        const val MAX_COMPRESSION_RATIO = 200L
    }
}

internal fun isPathInside(root: java.nio.file.Path, target: java.nio.file.Path): Boolean =
    target.normalize().startsWith(root.normalize())
