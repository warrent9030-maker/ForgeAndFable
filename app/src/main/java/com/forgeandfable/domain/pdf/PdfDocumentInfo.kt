package com.forgeandfable.domain.pdf

import com.forgeandfable.domain.epub.EpubBookInfo
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/**
 * Title and author from a PDF's document information dictionary
 * (`/Info` in the trailer), so an import isn't named after its file
 * (lens ux-2026-10-27-1). Android's PdfRenderer doesn't expose it.
 *
 * Only the first and last [WINDOW_BYTES] are searched: writers put the
 * trailer at the end and the info object at either end. Anything else,
 * including encrypted files, returns null and the filename is used.
 */
internal object PdfDocumentInfo {
    fun read(file: File): EpubBookInfo? = runCatching {
        RandomAccessFile(file, "r").use { input ->
            val length = input.length()
            val tail = input.latin1(maxOf(0L, length - WINDOW_BYTES), minOf(length, WINDOW_BYTES).toInt())
            if (!tail.contains("%%EOF") || tail.contains("/Encrypt")) return null
            val infoAt = tail.lastIndexOf("/Info")
            if (infoAt < 0) return null
            val afterKey = tail.substring(infoAt + "/Info".length).trimStart()
            val dictionary = if (afterKey.startsWith("<<")) {
                afterKey
            } else {
                val ref = REFERENCE.find(afterKey)?.takeIf { it.range.first == 0 } ?: return null
                val (number, generation) = ref.destructured
                val objectStart = Regex("""(?<![0-9])$number\s+$generation\s+obj\b""")
                val head = { input.latin1(0, minOf(length, WINDOW_BYTES).toInt()) }
                (objectStart.find(tail)?.let { tail.substring(it.range.last + 1) }
                    ?: head().let { text -> objectStart.find(text)?.let { text.substring(it.range.last + 1) } })
                    ?.trimStart()
                    ?.takeIf { it.startsWith("<<") }
                    ?: return null
            }
            val title = stringValue(dictionary, "Title")
            val author = stringValue(dictionary, "Author")
            if (title == null && author == null) null else EpubBookInfo(title = title, author = author)
        }
    }.getOrNull()

    /**
     * The text of `/[key] (...)` or `/[key] <hex>` among the top-level entries
     * of the dictionary [dictionary] starts with, decoded and tidied. Keys in
     * nested dictionaries don't count.
     */
    private fun stringValue(dictionary: String, key: String): String? {
        val name = "/$key"
        var depth = 0
        var index = 0
        while (index < dictionary.length) {
            when {
                dictionary[index] == '(' -> index = skipLiteral(dictionary, index)
                dictionary.startsWith("<<", index) -> { depth++; index += 2 }
                dictionary.startsWith(">>", index) -> { if (--depth == 0) return null; index += 2 }
                // A hex string such as <0041> can close right before ">>".
                dictionary[index] == '<' -> index = dictionary.indexOf('>', index).let { if (it < 0) dictionary.length else it + 1 }
                depth == 1 && dictionary.startsWith(name, index) &&
                    dictionary.getOrNull(index + name.length)?.let { it.isWhitespace() || it == '(' || it == '<' } == true -> {
                    var start = index + name.length
                    while (start < dictionary.length && dictionary[start].isWhitespace()) start++
                    val bytes = when {
                        dictionary.startsWith("<<", start) -> return null
                        dictionary.getOrNull(start) == '(' -> literal(dictionary, start)
                        dictionary.getOrNull(start) == '<' -> hex(dictionary, start) ?: return null
                        else -> return null
                    }
                    return decode(bytes).replace(WHITESPACE_RUN, " ").trim().takeIf { it.isNotEmpty() }
                }
                else -> index++
            }
        }
        return null
    }

    private fun skipLiteral(text: String, start: Int): Int {
        var depth = 0
        var index = start
        while (index < text.length) {
            when (text[index]) {
                '\\' -> index++
                '(' -> depth++
                ')' -> if (--depth == 0) return index + 1
            }
            index++
        }
        return text.length
    }

    /** A literal string: balanced parentheses, backslash escapes and octal codes. */
    private fun literal(text: String, start: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var depth = 0
        var index = start
        while (index < text.length) {
            val char = text[index]
            when {
                char == '\\' && index + 1 < text.length -> {
                    val next = text[index + 1]
                    index += 2
                    when (next) {
                        'n' -> out.write('\n'.code)
                        'r' -> out.write('\r'.code)
                        't' -> out.write('\t'.code)
                        'b' -> out.write('\b'.code)
                        'f' -> out.write(0x0C)
                        '\r', '\n' -> if (next == '\r' && text.getOrNull(index) == '\n') index++
                        in '0'..'7' -> {
                            var value = next - '0'
                            var digits = 1
                            while (digits < 3 && text.getOrNull(index) in '0'..'7') {
                                value = value * 8 + (text[index++] - '0')
                                digits++
                            }
                            out.write(value and 0xff)
                        }
                        else -> out.write(next.code and 0xff)
                    }
                    continue
                }
                char == '(' -> { if (depth++ > 0) out.write(char.code) }
                char == ')' -> { if (--depth == 0) return out.toByteArray(); out.write(char.code) }
                else -> out.write(char.code and 0xff)
            }
            index++
        }
        return out.toByteArray()
    }

    private fun hex(text: String, start: Int): ByteArray? {
        val end = text.indexOf('>', start)
        if (end < 0) return null
        val digits = text.substring(start + 1, end).filter { !it.isWhitespace() }
        if (digits.any { Character.digit(it, 16) < 0 }) return null
        val padded = if (digits.length % 2 == 1) digits + "0" else digits
        return ByteArray(padded.length / 2) { padded.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /** UTF-16 with a byte-order mark, UTF-8 with one, else PDFDocEncoding. */
    private fun decode(bytes: ByteArray): String = when {
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
            String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        else -> buildString {
            bytes.forEach { byte ->
                val code = byte.toInt() and 0xff
                append(if (code in 0x80..0xA0) PDF_DOC_HIGH[code - 0x80] else code.toChar())
            }
        }
    }

    private fun RandomAccessFile.latin1(offset: Long, length: Int): String {
        seek(offset)
        return String(ByteArray(length).also { readFully(it) }, Charsets.ISO_8859_1)
    }

    /** PDFDocEncoding 0x80..0xA0 (PDF 32000-1 Annex D); elsewhere it matches Latin-1. */
    private const val PDF_DOC_HIGH =
        "•†‡…—–ƒ⁄‹›−‰„“”‘" +
            "’‚™ﬁﬂŁŒŠŸŽıłœšž�€"

    private const val WINDOW_BYTES = 1L * 1024 * 1024
    private val REFERENCE = Regex("""(\d+)\s+(\d+)\s+R\b""")
    private val WHITESPACE_RUN = Regex("""\s+""")
}
