package com.forgeandfable.domain.mobi

import com.forgeandfable.domain.epub.EpubBookInfo
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * Title, author and cover from a MOBI or AZW3 file's first record and EXTH
 * header, without decoding the book. Cheap enough to run on import, where the
 * filename used to stand in for both (lens ux-2026-10-27-1).
 */
internal object KindleBookInfo {
    fun read(file: File): EpubBookInfo? = runCatching {
        RandomAccessFile(file, "r").use { read(it) }
    }.getOrNull()

    private fun read(input: RandomAccessFile): EpubBookInfo? {
        val header = input.bytesAt(0, PDB_HEADER_SIZE)
        if (String(header, 60, 8, Charsets.US_ASCII) != "BOOKMOBI") return null
        val recordCount = u16(header, 76)
        if (recordCount < 2) return null
        val table = input.bytesAt(PDB_HEADER_SIZE.toLong(), recordCount * 8)
        val offsets = (0 until recordCount).map { u32(table, it * 8) }
        val recordEnd = { index: Int -> if (index + 1 < recordCount) offsets[index + 1] else input.length() }

        val record0Length = recordEnd(0) - offsets[0]
        if (record0Length !in 0x84..MAX_RECORD0_BYTES) return null
        val record0 = input.bytesAt(offsets[0], record0Length.toInt())
        if (String(record0, 16, 4, Charsets.US_ASCII) != "MOBI") return null
        val charset = if (u32(record0, 28) == UTF8_CODE_PAGE) Charsets.UTF_8 else Charset.forName("windows-1252")

        val authors = mutableListOf<String>()
        var exthTitle: String? = null
        var coverOffset: Long? = null
        if (u32(record0, 0x80) and EXTH_PRESENT != 0L) {
            val exth = 16 + u32(record0, 20).toInt()
            if (exth + 12 <= record0.size && String(record0, exth, 4, Charsets.US_ASCII) == "EXTH") {
                var position = exth + 12
                repeat(u32(record0, exth + 8).toInt()) {
                    if (position + 8 > record0.size) return@repeat
                    val type = u32(record0, position).toInt()
                    val length = u32(record0, position + 4).toInt()
                    if (length < 8 || position + length > record0.size) return@repeat
                    val data = record0.copyOfRange(position + 8, position + length)
                    when (type) {
                        EXTH_AUTHOR -> text(data, charset)?.let(authors::add)
                        EXTH_TITLE -> exthTitle = text(data, charset)
                        EXTH_COVER -> if (data.size == 4) coverOffset = u32(data, 0)
                    }
                    position += length
                }
            }
        }

        val fullNameOffset = u32(record0, 0x54).toInt()
        val fullNameLength = u32(record0, 0x58).toInt()
        val fullName = if (fullNameLength > 0 && fullNameOffset >= 0 && fullNameOffset + fullNameLength <= record0.size) {
            text(record0.copyOfRange(fullNameOffset, fullNameOffset + fullNameLength), charset)
        } else {
            null
        }

        val firstResource = u32(record0, 0x6C)
        val cover = coverOffset
            ?.takeIf { it != NONE && firstResource != NONE }
            ?.let { (firstResource + it).toInt() }
            ?.takeIf { it in 1 until recordCount }
            ?.let { index ->
                val length = recordEnd(index) - offsets[index]
                if (length !in 1..MAX_COVER_BYTES) return@let null
                input.bytesAt(offsets[index], length.toInt())
            }
            ?.takeIf { Kf8Reader.imageExtension(it) != null }

        val title = exthTitle ?: fullName
        val author = authors.distinct().joinToString(", ").ifBlank { null }
        if (title == null && author == null && cover == null) return null
        return EpubBookInfo(title = title, author = author, cover = cover)
    }

    private fun text(bytes: ByteArray, charset: Charset): String? =
        String(bytes, charset).replace(WHITESPACE_RUN, " ").trim().takeIf { it.isNotEmpty() }

    private fun RandomAccessFile.bytesAt(offset: Long, length: Int): ByteArray {
        require(offset >= 0 && length >= 0 && offset + length <= length()) { "Kindle record is truncated." }
        seek(offset)
        return ByteArray(length).also { readFully(it) }
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    /** Unsigned, so the 0xFFFFFFFF "none" markers survive. */
    private fun u32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)

    private const val PDB_HEADER_SIZE = 78
    private const val MAX_RECORD0_BYTES = 1L * 1024 * 1024
    private const val MAX_COVER_BYTES = 8L * 1024 * 1024
    private const val UTF8_CODE_PAGE = 65001L
    private const val EXTH_PRESENT = 0x40L
    private const val EXTH_AUTHOR = 100
    private const val EXTH_TITLE = 503
    private const val EXTH_COVER = 201
    private const val NONE = 0xFFFFFFFFL
    private val WHITESPACE_RUN = Regex("""\s+""")
}
