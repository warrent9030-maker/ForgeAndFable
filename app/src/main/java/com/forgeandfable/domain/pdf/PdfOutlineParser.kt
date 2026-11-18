package com.forgeandfable.domain.pdf

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/** One line of a PDF's own outline (its bookmarks), in reading order. */
data class PdfOutlineEntry(
    val title: String,
    val pageNumber: Int,
    val depth: Int = 0,
)

/**
 * Reads a PDF's document outline — the table of contents a PDF carries in its
 * catalog — so the reader can offer one.
 *
 * `PdfRenderer` renders pages but exposes no outline at all, so the file is
 * scanned here instead. Objects are collected by scanning for `obj` markers
 * rather than by following the cross-reference table, so a damaged or
 * incrementally updated table costs nothing, and objects inside compressed
 * object streams (PDF 1.5+) are expanded by inflating them. Anything unexpected
 * ends with no outline rather than an error, because a missing table of
 * contents is not a broken book.
 */
object PdfOutlineParser {
    fun parse(bytes: ByteArray, pageCount: Int): List<PdfOutlineEntry> = runCatching {
        if (pageCount <= 0 || bytes.size > MAX_BYTES) return emptyList()
        val objects = PdfObjects.of(bytes)
        val catalog = objects.catalog() ?: return emptyList()
        val pageOrder = objects.pageOrder(catalog) ?: return emptyList()
        val outlines = objects.reference(objects.body(catalog).orEmpty(), "Outlines")
            ?.let(objects::body)
            ?: return emptyList()
        val namedDestinations = objects.namedDestinations(catalog)
        val entries = mutableListOf<PdfOutlineEntry>()
        // One budget for the whole document and one set of items already
        // listed: a damaged outline can point at itself, and walking it must not
        // cost more than walking a sound one.
        val visited = mutableSetOf<Int>()
        var budget = MAX_OUTLINE_ITEMS

        fun walk(itemRef: Int?, depth: Int) {
            if (depth > MAX_OUTLINE_DEPTH) return
            var current = itemRef
            while (current != null && budget > 0) {
                if (!visited.add(current)) return
                val item = objects.body(current) ?: return
                budget--
                val title = decodePdfText(titleValue(item))
                val page = objects.destinationPage(item, namedDestinations)
                    ?.let { pageOrder.indexOf(it) + 1 }
                    ?.takeIf { it in 1..pageCount }
                if (title != null && page != null) {
                    entries += PdfOutlineEntry(title, page, depth)
                }
                walk(objects.reference(item, "First"), depth + 1)
                current = objects.reference(item, "Next")
            }
        }
        walk(objects.reference(outlines, "First"), 0)
        entries
    }.getOrDefault(emptyList())

    private const val MAX_BYTES = 48L * 1024L * 1024L
    private const val MAX_OUTLINE_ITEMS = 2_000
    private const val MAX_OUTLINE_DEPTH = 8
}

/** A PDF text string is UTF-16BE behind a byte-order mark, else PDFDocEncoding (≈ Latin-1). */
private fun decodePdfText(raw: String?): String? {
    val value = raw?.trim() ?: return null
    val text = when {
        value.startsWith("<") && value.endsWith(">") -> {
            val hex = value.substring(1, value.length - 1).filterNot { it.isWhitespace() }
            val bytes = ByteArray(hex.length / 2) { index ->
                hex.substring(index * 2, index * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            } else {
                String(bytes, Charsets.ISO_8859_1)
            }
        }
        value.startsWith("(") -> unescapePdfLiteral(pdfLiteral(value) ?: value.removeSurrounding("(", ")"))
        else -> value
    }
    return text.replace(Regex("""\s+"""), " ").trim().takeIf { it.isNotEmpty() }
}

/** The literal from its opening bracket to its matching close, honouring backslash escapes. */
private fun pdfLiteral(value: String): String? {
    var depth = 0
    var index = 0
    while (index < value.length) {
        when {
            value[index] == '\\' -> index++
            value[index] == '(' -> depth++
            value[index] == ')' -> {
                depth--
                if (depth == 0) return value.substring(1, index)
            }
        }
        index++
    }
    return null
}

private fun unescapePdfLiteral(literal: String): String = buildString {
    var index = 0
    while (index < literal.length) {
        val char = literal[index]
        if (char != '\\' || index == literal.lastIndex) {
            append(char)
            index++
            continue
        }
        index++
        when (val escape = literal[index]) {
            'n' -> append('\n')
            'r' -> append('\r')
            't' -> append('\t')
            'b' -> append('\b')
            'f' -> append('\u000C')
            in '0'..'7' -> {
                val digits = literal.substring(index).takeWhile { it in '0'..'7' }.take(3)
                append(digits.toInt(8).toChar())
                index += digits.length - 1
            }
            else -> append(escape)
        }
        index++
    }
}

private val PDF_TITLE = Regex("""/Title\s*(\((?:\\[\s\S]|[^\\()])*\)|<[0-9A-Fa-f\s]*>)""")

private fun titleValue(body: String): String? =
    PDF_TITLE.find(body)?.groupValues?.get(1)?.trim()

/** The objects in a PDF, keyed by object number, with the lookups an outline needs. */
private class PdfObjects(private val bodies: Map<Int, String>, private val raw: String) {
    fun body(number: Int): String? = bodies[number]

    /** The document catalog: the trailer's `/Root`, else the first `/Type /Catalog`. */
    fun catalog(): Int? =
        ROOT.findAll(raw).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
            ?: bodies.entries.firstOrNull { CATALOG.containsMatchIn(it.value) }?.key

    /** Page object numbers in reading order, walked from the catalog's page tree. */
    fun pageOrder(catalog: Int): List<Int>? {
        val root = reference(body(catalog).orEmpty(), "Pages") ?: return null
        val pages = mutableListOf<Int>()
        val visited = mutableSetOf<Int>()

        fun walk(number: Int, depth: Int) {
            if (depth > MAX_PAGE_TREE_DEPTH || !visited.add(number) || pages.size > MAX_PAGES) return
            val kids = body(number)?.let { arrayAfter(it, "Kids") } ?: return
            REF.findAll(kids).forEach { match ->
                val child = match.groupValues[1].toInt()
                val childBody = body(child) ?: return@forEach
                if (arrayAfter(childBody, "Kids") == null) {
                    if (pages.size <= MAX_PAGES) pages += child
                } else {
                    walk(child, depth + 1)
                }
            }
        }
        walk(root, 0)
        return pages.takeIf { it.isNotEmpty() }
    }

    /** Named destinations, from the catalog's `/Dests` dictionary or its `/Names` tree. */
    fun namedDestinations(catalog: Int): Map<String, String> {
        val destinations = mutableMapOf<String, String>()
        val catalogBody = body(catalog).orEmpty()
        val dictionary = reference(catalogBody, "Dests")?.let(::body) ?: scopeAfter(catalogBody, "Dests")
        dictionary?.let { dests ->
            NAMED_DEST.findAll(dests).forEach { match ->
                destinations[match.groupValues[1]] = match.groupValues[2]
            }
        }
        destinationNameTree(catalogBody)?.let { tree ->
            NAME_TREE_ENTRY.findAll(tree).forEach { match ->
                val key = decodePdfText("(${match.groupValues[1]})") ?: return@forEach
                destinations[key] = match.groupValues[2]
            }
        }
        return destinations
    }

    private fun destinationNameTree(catalogBody: String): String? {
        val names = scopeAfter(catalogBody, "Names") ?: return null
        return reference(names, "Dests")?.let(::body) ?: names
    }

    /** The page object number an outline item points at, through `/Dest` or a `/GoTo` action. */
    fun destinationPage(item: String, named: Map<String, String>): Int? {
        val dest = destination(item)?.trim() ?: return null
        // A destination is a page array, an indirect reference to one, or a name
        // — spelled `/Name` or, in older writers, as a string `(Name)`.
        val name = when {
            dest.startsWith("/") -> dest.removePrefix("/")
            dest.startsWith("(") || dest.startsWith("<") -> decodePdfText(dest) ?: return null
            else -> null
        }
        val resolved = if (name != null) named[name] ?: return null else dest
        val indirect = REF.matchEntire(resolved)
        if (indirect != null) {
            // The destination is an object of its own: usually the array itself.
            return REF.find(body(indirect.groupValues[1].toInt()).orEmpty())?.groupValues?.get(1)?.toInt()
        }
        return REF.find(resolved)?.groupValues?.get(1)?.toInt()
    }

    /** A destination array, or the `/D` of the `/GoTo` action that carries one. */
    private fun destination(text: String): String? {
        destAfter(text, "Dest")?.let { return it }
        destAfter(text, "D")?.let { return it }
        val action = destAfter(text, "A") ?: return null
        val actionBody = REF.matchEntire(action.trim())
            ?.let { body(it.groupValues[1].toInt()) }
            ?: action
        return destAfter(actionBody, "D")
    }

    private fun destAfter(text: String, key: String): String? {
        val match = Regex("""/$key\b""").find(text) ?: return null
        return tokenAfter(text, match.range.last + 1)
    }

    /** A destination's first token: an array, a name, a string, or an indirect reference. */
    private fun tokenAfter(text: String, from: Int): String? {
        var index = from
        while (index < text.length && text[index].isWhitespace()) index++
        if (index >= text.length) return null
        return when (text[index]) {
            '[' -> balanced(text, index, '[', ']')
            '(' -> balanced(text, index, '(', ')')
            '<' -> balanced(text, index, '<', '>')
            '/' -> text.substring(index).takeWhile { !it.isWhitespace() && it !in "[]<>()" }
            else -> REF.find(text, index)?.takeIf { it.range.first == index }?.value
        }
    }

    fun reference(text: String, key: String): Int? {
        val match = Regex("""/$key\b\s*(\d+)\s+\d+\s+R""").find(text) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    private fun arrayAfter(text: String, key: String): String? =
        scopeAfter(text, key)?.takeIf { it.startsWith("[") }

    private fun scopeAfter(text: String, key: String): String? {
        val match = Regex("""/$key\b""").find(text) ?: return null
        var index = match.range.last + 1
        while (index < text.length && text[index].isWhitespace()) index++
        if (index >= text.length) return null
        return when (text[index]) {
            '[' -> balanced(text, index, '[', ']')
            '<' -> balanced(text, index, '<', '>')
            '/' -> text.substring(index).takeWhile { !it.isWhitespace() && it !in "[]<>()" }
            else -> null
        }
    }

    /** The bracketed run starting at [from], counting nesting of [open]/[close]. */
    private fun balanced(text: String, from: Int, open: Char, close: Char): String? {
        var depth = 0
        var index = from
        while (index < text.length) {
            val char = text[index]
            if (open == '(' && char == '\\') {
                index += 2
                continue
            }
            if (char == open) depth++
            if (char == close) {
                depth--
                if (depth == 0) return text.substring(from, index + 1)
            }
            index++
            if (index - from > MAX_SCOPE_CHARS) return null
        }
        return null
    }

    companion object {
        private val REF = Regex("""(\d+)\s+\d+\s+R""")
        private val ROOT = Regex("""/Root\s+(\d+)\s+\d+\s+R""")
        private val CATALOG = Regex("""/Type\s*/Catalog""")
        private val NAMED_DEST = Regex("""/([^\s/\[\]<>()]+)\s*(\[[^\]]*\]|\d+\s+\d+\s+R)""")
        private val NAME_TREE_ENTRY = Regex("""\(([^)]*)\)\s*(\[[^\]]*\]|\d+\s+\d+\s+R)""")
        private val OBJECT = Regex("""(?s)(\d+)\s+(\d+)\s+obj\b(.*?)endobj""")
        private val OBJECT_STREAM = Regex("""/Type\s*/ObjStm""")
        private const val MAX_PAGE_TREE_DEPTH = 12
        private const val MAX_PAGES = 100_000
        private const val MAX_SCOPE_CHARS = 200_000
        private const val MAX_STREAM_BYTES = 8 * 1024 * 1024

        /**
         * Objects by number. A PDF saved incrementally redefines object numbers
         * in later revisions, and the renderer follows the newest one, so the
         * definition furthest into the file wins; objects carried inside an
         * object stream take that stream's position.
         */
        fun of(bytes: ByteArray): PdfObjects {
            val raw = String(bytes, Charsets.ISO_8859_1)
            val bodies = mutableMapOf<Int, String>()
            val positions = mutableMapOf<Int, Long>()

            fun define(number: Int, body: String, position: Long) {
                if (position >= (positions[number] ?: -1L)) {
                    bodies[number] = body
                    positions[number] = position
                }
            }

            val objectStreams = mutableListOf<Pair<Long, String>>()
            OBJECT.findAll(raw).forEach { match ->
                val body = match.groupValues[3]
                define(match.groupValues[1].toInt(), body, match.range.first.toLong())
                if (OBJECT_STREAM.containsMatchIn(body)) {
                    objectStreams += match.range.first.toLong() to body
                }
            }
            objectStreams.sortedBy { it.first }.forEach { (position, body) ->
                expandObjectStream(body, position, ::define)
            }
            return PdfObjects(bodies, raw)
        }

        /**
         * An object stream's data starts with `/N` pairs of "object number,
         * offset", and `/First` is where the first object's bytes begin; both
         * come from the stream's dictionary, not from the data.
         */
        private fun expandObjectStream(
            body: String,
            position: Long,
            define: (number: Int, body: String, position: Long) -> Unit,
        ) {
            val count = intEntry(body, "N") ?: return
            val first = intEntry(body, "First") ?: return
            if (count <= 0) return
            val decoded = decodeStream(body) ?: return
            val numbers = leadingInts(decoded, count * 2)
            if (numbers.size < count * 2) return
            val pairs = (0 until count).map { index -> numbers[index * 2] to numbers[index * 2 + 1] }
            pairs.forEachIndexed { index, (number, offset) ->
                val end = pairs.getOrNull(index + 1)?.second ?: (decoded.length - first)
                val start = (first + offset).coerceIn(0, decoded.length)
                val stop = (first + end).coerceIn(start, decoded.length)
                define(number, decoded.substring(start, stop), position)
            }
        }

        private fun intEntry(body: String, key: String): Int? =
            Regex("""/$key\b\s*(\d+)""").find(body)?.groupValues?.get(1)?.toIntOrNull()

        /** The first [wanted] integers of an object stream's header. */
        private fun leadingInts(text: String, wanted: Int): List<Int> {
            val numbers = ArrayList<Int>(wanted)
            var index = 0
            while (numbers.size < wanted && index < text.length) {
                if (text[index] == '-' || text[index].isDigit()) {
                    var end = index + 1
                    while (end < text.length && text[end].isDigit()) end++
                    text.substring(index, end).toIntOrNull()?.let(numbers::add)
                    index = end
                } else {
                    index++
                }
            }
            return numbers
        }

        private fun decodeStream(body: String): String? {
            val inflater = Inflater()
            return try {
                val marker = body.indexOf("stream")
                if (marker < 0) return null
                var start = marker + "stream".length
                start += when {
                    body.startsWith("\r\n", start) -> 2
                    body.startsWith("\n", start) || body.startsWith("\r", start) -> 1
                    else -> 0
                }
                val end = body.indexOf("endstream")
                if (end <= start) return null
                inflater.setInput(body.substring(start, end).toByteArray(Charsets.ISO_8859_1))
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (!inflater.finished() && out.size() < MAX_STREAM_BYTES) {
                    val read = inflater.inflate(buffer)
                    // No progress means a stream this inflater cannot decode (a
                    // preset dictionary, or truncated data); stop rather than spin.
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
                String(out.toByteArray(), Charsets.ISO_8859_1)
            } catch (_: Exception) {
                null
            } finally {
                inflater.end()
            }
        }
    }
}
