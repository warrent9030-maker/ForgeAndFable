package com.forgeandfable.domain.epub

import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Reads a book's own table of contents: the EPUB 3 navigation document, or
 * the EPUB 2 NCX. Entries are flattened in reading order with their nesting
 * depth, and keep only targets that land in the spine.
 */
internal object EpubTocParser {
    /**
     * @param docPath zip path of the navigation document; its hrefs are relative to it.
     * @param chapterByPath zip path of each spine chapter to its position in the chapter list.
     */
    fun fromNav(doc: Document, docPath: String, chapterByPath: Map<String, Int>): List<EpubTocEntry> {
        val navs = doc.elements("nav")
        val nav = navs.firstOrNull { nav ->
            val type = nav.getAttributeNS(OPS_NAMESPACE, "type").ifBlank { nav.getAttribute("epub:type") }
            type.split(Regex("""\s+""")).any { it == "toc" }
        } ?: navs.firstOrNull() ?: return emptyList()
        val list = nav.descendants("ol").firstOrNull() ?: return emptyList()
        val baseDir = directoryOf(docPath)
        val entries = mutableListOf<EpubTocEntry>()

        fun walk(ol: Element, depth: Int) {
            ol.children("li").forEach { li ->
                val label = li.children().firstOrNull { it.name == "a" || it.name == "span" }
                val nested = li.children("ol").firstOrNull()
                val target = label?.getAttribute("href")?.takeIf { it.isNotBlank() }
                    ?.let { resolveTarget(baseDir, it, chapterByPath) }
                    // A heading with no link of its own opens at its first linked child.
                    ?: nested?.descendants("a")?.firstNotNullOfOrNull { a ->
                        resolveTarget(baseDir, a.getAttribute("href"), chapterByPath)
                    }
                val title = label?.textContent?.oneLine().orEmpty()
                if (target != null && title.isNotEmpty()) {
                    entries += EpubTocEntry(title, target.first, target.second, depth)
                }
                if (nested != null) walk(nested, depth + 1)
            }
        }
        walk(list, 0)
        return entries
    }

    fun fromNcx(doc: Document, docPath: String, chapterByPath: Map<String, Int>): List<EpubTocEntry> {
        val navMap = doc.elements("navMap").firstOrNull() ?: return emptyList()
        val baseDir = directoryOf(docPath)
        val entries = mutableListOf<EpubTocEntry>()

        fun walk(parent: Element, depth: Int) {
            parent.children("navPoint").forEach { point ->
                val title = point.children("navLabel").firstOrNull()
                    ?.children("text")?.firstOrNull()
                    ?.textContent?.oneLine().orEmpty()
                val src = point.children("content").firstOrNull()?.getAttribute("src").orEmpty()
                val target = resolveTarget(baseDir, src, chapterByPath)
                if (target != null && title.isNotEmpty()) {
                    entries += EpubTocEntry(title, target.first, target.second, depth)
                }
                walk(point, depth + 1)
            }
        }
        walk(navMap, 0)
        return entries
    }

    private fun resolveTarget(
        baseDir: String,
        href: String,
        chapterByPath: Map<String, Int>,
    ): Pair<Int, String?>? {
        if (href.isBlank() || href.contains("://")) return null
        val chapter = chapterByPath[resolveEpubPath(baseDir, href)] ?: return null
        val fragment = href.substringAfter('#', missingDelimiterValue = "").takeIf { it.isNotBlank() }
        return chapter to fragment
    }

    private fun directoryOf(path: String): String =
        path.substringBeforeLast('/', missingDelimiterValue = "").let { if (it.isBlank()) "" else "$it/" }

    private val Element.name: String get() = localName ?: nodeName.substringAfter(':')

    private fun Element.children(name: String? = null): List<Element> {
        val nodes = childNodes
        return (0 until nodes.length)
            .mapNotNull { nodes.item(it) as? Element }
            .filter { name == null || it.name == name }
    }

    private fun Element.descendants(name: String): List<Element> {
        val nodes = getElementsByTagName("*")
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.filter { it.name == name }
    }

    private fun Document.elements(name: String): List<Element> = documentElement?.let { root ->
        listOfNotNull(root.takeIf { it.name == name }) + root.descendants(name)
    }.orEmpty()

    private fun String.oneLine(): String = replace(Regex("""\s+"""), " ").trim()

    private const val OPS_NAMESPACE = "http://www.idpf.org/2007/ops"
}
