package com.forgeandfable.data.opds

import com.forgeandfable.data.localimport.LocalFileImportMetadata
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.xml.SafeXml
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.w3c.dom.Element
import java.net.URLEncoder

/**
 * Reads OPDS 1.2 Atom feeds and OpenSearch descriptions. Relative links are
 * resolved against the URL the document came from.
 */
object OpdsParser {
    /** @throws OpdsException [OpdsError.NOT_OPDS] for anything that isn't an Atom feed or entry. */
    fun parseFeed(xml: String, documentUrl: String): OpdsFeed {
        val root = parseRoot(xml)
        val base = documentUrl.toHttpUrl()
        return when {
            root.isAtom("feed") -> {
                val links = root.links()
                OpdsFeed(
                    title = root.childText("title") ?: base.host,
                    entries = root.atomChildren("entry")
                        .map { entry(it, base) }
                        .filter { it.isBook || it.navigationUrl != null },
                    nextUrl = links.firstOrNull { it.rel == "next" }?.resolve(base),
                    search = search(links, base),
                )
            }
            // A server may answer a book link with a single entry document.
            root.isAtom("entry") -> entry(root, base).let { OpdsFeed(title = it.title, entries = listOf(it)) }
            else -> throw OpdsException(OpdsError.NOT_OPDS)
        }
    }

    /** The Atom search template an OpenSearch description offers, made absolute; null if it has none. */
    fun parseOpenSearchTemplate(xml: String, documentUrl: String): String? {
        val root = parseRoot(xml)
        if (root.localName != "OpenSearchDescription") return null
        val urls = root.childElements().filter { it.localName == "Url" && it.getAttribute("template").isNotBlank() }
        val url = urls.firstOrNull { it.getAttribute("type").contains("atom+xml") } ?: urls.firstOrNull() ?: return null
        return absoluteTemplate(url.getAttribute("template"), documentUrl.toHttpUrl())
    }

    /** Fills a search template: the query for `{searchTerms}`, nothing for any other parameter. */
    fun fillSearchTemplate(template: String, query: String): String {
        val terms = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        return template.replace(SEARCH_TERMS, terms).replace(PLACEHOLDER, "")
    }

    /** The importable format of an acquisition link's MIME type, or null when the app can't open it. */
    fun formatFor(mimeType: String): MediaFormat? = when (mimeType) {
        "audio/x-m4b", "audio/m4b" -> MediaFormat.M4B
        else -> LocalFileImportMetadata.inferFormat("", mimeType)
    }

    private fun parseRoot(xml: String): Element =
        runCatching { SafeXml.parse(xml).documentElement }.getOrNull()
            ?: throw OpdsException(OpdsError.NOT_OPDS)

    private fun entry(element: Element, base: HttpUrl): OpdsEntry {
        val links = element.links()
        val acquisitionLinks = links.filter { it.rel?.startsWith(ACQUISITION) == true }
        val isBook = acquisitionLinks.isNotEmpty()
        val acquisitions = acquisitionLinks
            // Buy, borrow, subscribe and samples aren't the book itself.
            .filter { it.rel == ACQUISITION || it.rel == OPEN_ACCESS }
            .mapNotNull { link ->
                val mime = link.type?.substringBefore(';')?.trim()?.lowercase() ?: return@mapNotNull null
                val format = formatFor(mime) ?: return@mapNotNull null
                val url = link.resolve(base) ?: return@mapNotNull null
                OpdsAcquisition(url = url, mimeType = mime, format = format, label = link.title)
            }
            .distinctBy { it.url }
        val navigation = if (isBook) {
            null
        } else {
            val feeds = links.filter { it.type?.contains("atom+xml") == true && it.rel !in NOT_NAVIGATION }
            (feeds.firstOrNull { it.rel == "subsection" } ?: feeds.firstOrNull())?.resolve(base)
        }
        val cover = links.firstOrNull { it.rel in COVER_RELS }?.resolve(base)
        val thumbnail = links.firstOrNull { it.rel in THUMBNAIL_RELS }?.resolve(base)
        return OpdsEntry(
            title = element.childText("title") ?: "Untitled",
            authors = element.atomChildren("author").mapNotNull { it.childText("name") },
            summary = (element.atomChildren("summary") + element.atomChildren("content"))
                .firstNotNullOfOrNull(::plainText),
            navigationUrl = navigation,
            isBook = isBook,
            acquisitions = acquisitions,
            coverUrl = cover ?: thumbnail,
            thumbnailUrl = thumbnail ?: cover,
        )
    }

    private fun search(links: List<Link>, base: HttpUrl): OpdsSearch? {
        val searchLinks = links.filter { it.rel == "search" && it.href.isNotBlank() }
        searchLinks.firstOrNull { it.type?.contains("atom+xml") == true && SEARCH_TERMS.containsMatchIn(it.href) }
            ?.let { link -> absoluteTemplate(link.href, base)?.let { return OpdsSearch.Template(it) } }
        return searchLinks.firstOrNull { it.type?.contains("opensearchdescription") == true }
            ?.resolve(base)
            ?.let(OpdsSearch::Description)
    }

    /**
     * Makes a template absolute without mangling its `{placeholders}`, which
     * URL resolution would otherwise percent-encode.
     */
    private fun absoluteTemplate(template: String, base: HttpUrl): String? {
        val placeholders = PLACEHOLDER.findAll(template).map { it.value }.toList()
        var tokenized = template.trim()
        placeholders.forEachIndexed { index, placeholder -> tokenized = tokenized.replaceFirst(placeholder, token(index)) }
        var resolved = base.resolve(tokenized)?.let { secure(it, base) }?.toString() ?: return null
        placeholders.forEachIndexed { index, placeholder -> resolved = resolved.replaceFirst(token(index), placeholder) }
        return resolved
    }

    private fun token(index: Int) = "opdsparam${index}x"

    /**
     * A feed's http:// links are tried over https:// (Gutenberg's own search
     * template is http://), unless a home server's feed points at a home
     * server: plain http stays on the home network.
     */
    private fun secure(url: HttpUrl, base: HttpUrl): HttpUrl {
        if (url.scheme != "http") return url
        if (base.scheme == "http" && OpdsHomeNetwork.looksHome(base.host) && OpdsHomeNetwork.looksHome(url.host)) return url
        return url.newBuilder().scheme("https").build()
    }

    /** Summary or content as plain text; HTML content loses its tags. */
    private fun plainText(element: Element): String? {
        val raw = element.textContent ?: return null
        val text = if (element.getAttribute("type") == "html" || raw.contains('<')) {
            decodeEntities(raw.replace(BLOCK_BREAK, "\n").replace(TAG, ""))
        } else {
            raw
        }
        return text.lines()
            .map { it.replace(WHITESPACE, " ").trim() }
            .filter(String::isNotEmpty)
            .joinToString("\n")
            .take(MAX_SUMMARY_CHARS)
            .takeIf(String::isNotBlank)
    }

    private fun decodeEntities(text: String): String = ENTITY.replace(text) { match ->
        val name = match.groupValues[1]
        when {
            name.startsWith("#x", ignoreCase = true) -> name.drop(2).toIntOrNull(16)?.let(::codePoint)
            name.startsWith("#") -> name.drop(1).toIntOrNull()?.let(::codePoint)
            else -> NAMED_ENTITIES[name]
        } ?: match.value
    }

    private fun codePoint(value: Int): String? = runCatching { String(Character.toChars(value)) }.getOrNull()

    private data class Link(val rel: String?, val href: String, val type: String?, val title: String?) {
        fun resolve(base: HttpUrl): String? = base.resolve(href.trim())?.let { secure(it, base) }?.toString()
    }

    private fun Element.links(): List<Link> = atomChildren("link").map { link ->
        Link(
            rel = link.getAttribute("rel").trim().takeIf(String::isNotEmpty),
            href = link.getAttribute("href"),
            type = link.getAttribute("type").takeIf(String::isNotEmpty),
            title = link.getAttribute("title").trim().takeIf(String::isNotEmpty),
        )
    }

    private fun Element.isAtom(name: String) = localName == name && (namespaceURI == ATOM || namespaceURI == null)

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun Element.atomChildren(name: String): List<Element> = childElements().filter { it.isAtom(name) }

    private fun Element.childText(name: String): String? =
        atomChildren(name).firstOrNull()?.textContent?.replace(WHITESPACE, " ")?.trim()?.takeIf(String::isNotEmpty)

    private const val ATOM = "http://www.w3.org/2005/Atom"
    private const val ACQUISITION = "http://opds-spec.org/acquisition"
    private const val OPEN_ACCESS = "http://opds-spec.org/acquisition/open-access"
    private const val MAX_SUMMARY_CHARS = 4_000
    private val COVER_RELS = setOf("http://opds-spec.org/image", "http://opds-spec.org/cover", "x-stanza-cover-image")
    private val THUMBNAIL_RELS = setOf(
        "http://opds-spec.org/image/thumbnail",
        "http://opds-spec.org/thumbnail",
        "x-stanza-cover-image-thumbnail",
    )
    private val NOT_NAVIGATION = setOf(
        "self", "up", "start", "search", "next", "previous", "prev", "first", "last", "http://opds-spec.org/facet",
    )
    private val SEARCH_TERMS = Regex("""\{searchTerms\??\}""")
    private val PLACEHOLDER = Regex("""\{[^{}]*\}""")
    private val WHITESPACE = Regex("""\s+""")
    private val TAG = Regex("""<[^>]*>""")
    private val BLOCK_BREAK = Regex("""(?i)<\s*(br|/p|/div|/li|/h[1-6])\b[^>]*>""")
    private val ENTITY = Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")
    private val NAMED_ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "mdash" to "—", "ndash" to "–", "hellip" to "…", "rsquo" to "’", "lsquo" to "‘",
        "rdquo" to "”", "ldquo" to "“",
    )
}

enum class OpdsError(val message: String) {
    INVALID_URL("Enter the catalogue's full address, for example https://books.example.com/opds."),
    HTTPS_REQUIRED("Catalogues on the internet need a secure https:// address. Plain http:// works only for servers on your home network."),
    UNREACHABLE("Couldn't reach the server. Check the address and your connection."),
    INSECURE("The server's secure connection couldn't be verified."),
    AUTH_REQUIRED("This catalogue needs a username and password."),
    AUTH_FAILED("The server didn't accept that username and password."),
    NOT_FOUND("There's no catalogue at that address."),
    NOT_OPDS("That address isn't an OPDS catalogue. Calibre-Web, for example, serves its catalogue at /opds."),
    OPDS2("This is an OPDS 2 catalogue. Only OPDS 1 catalogues are supported for now."),
    TOO_LARGE("That catalogue page is too large to open."),
    SEARCH_UNAVAILABLE("This catalogue's search isn't available right now."),
    SERVER("The server ran into a problem. Try again later."),
}

class OpdsException(val error: OpdsError, cause: Throwable? = null) : Exception(error.message, cause)
