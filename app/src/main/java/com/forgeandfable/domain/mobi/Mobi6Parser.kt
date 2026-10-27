package com.forgeandfable.domain.mobi

import android.content.Context
import com.forgeandfable.domain.epub.EpubChapter
import com.forgeandfable.domain.epub.EpubParseResult
import com.forgeandfable.domain.epub.EpubTocEntry
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class Mobi6Parser internal constructor(
    private val filesDirectory: File,
) : MobiParser {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context.filesDir)

    override suspend fun parse(filePath: String): EpubParseResult = withContext(Dispatchers.IO) {
        runCatching { parseFile(File(filePath)) }
            .getOrElse { error ->
                EpubParseResult.Error(error.message ?: "Failed to open MOBI book.")
            }
    }

    private fun parseFile(file: File): EpubParseResult {
        require(file.isFile && file.canRead()) { "The downloaded MOBI file is missing or unreadable." }
        require(file.length() in 1..MAX_FILE_BYTES) { "MOBI file is empty or too large to open safely." }
        val bytes = file.readBytes()
        require(bytes.size >= PDB_HEADER_SIZE) { "This is not a valid MOBI file." }
        require(ascii(bytes, 60, 8) == "BOOKMOBI") { "This file is not a supported MOBI book." }

        val recordCount = u16(bytes, 76)
        require(recordCount in 2..MAX_RECORDS) { "MOBI record table is invalid." }
        val tableEnd = PDB_HEADER_SIZE + recordCount * PDB_RECORD_ENTRY_SIZE
        require(tableEnd <= bytes.size) { "MOBI record table is truncated." }
        val offsets = (0 until recordCount).map { index -> u32(bytes, PDB_HEADER_SIZE + index * 8) }
        require(offsets.zipWithNext().all { (a, b) -> a in tableEnd until b && b <= bytes.size }) {
            "MOBI record offsets are invalid."
        }
        require(offsets.last() in tableEnd until bytes.size) { "MOBI final record offset is invalid." }

        val record0 = bytes.copyOfRange(offsets[0], offsets[1])
        require(record0.size >= 20 && ascii(record0, 16, 4) == "MOBI") {
            "PalmDOC-only files are not supported yet."
        }
        val compression = u16(record0, 0)
        val declaredTextLength = u32(record0, 4)
        val textRecordCount = u16(record0, 8)
        val encryption = u16(record0, 12)
        require(encryption == 0) { DRM_MESSAGE }

        // KF8 (AZW3) is read in full, whether it is the whole file or sits
        // after a MOBI6 copy in a joint .mobi; it keeps chapters and images
        // that the MOBI6 copy flattens or drops.
        val pdb = PdbFile(bytes, offsets)
        val version = if (record0.size >= 40) u32(record0, 36) else 0
        val firstResource = if (record0.size >= 0x70) u32(record0, 0x6C) else 0
        if (version >= 8) return parseKf8(file, pdb, base = 0, firstResource = firstResource)
        kf8Boundary(record0, pdb)?.let { boundary ->
            return parseKf8(file, pdb, base = boundary, firstResource = firstResource)
        }
        require(compression == COMPRESSION_NONE || compression == COMPRESSION_PALMDOC) {
            if (compression == COMPRESSION_HUFFDIC) {
                "HuffDic-compressed MOBI books are not supported yet."
            } else {
                "Unsupported MOBI compression type: $compression."
            }
        }
        require(declaredTextLength in 1..MAX_TEXT_BYTES) { "MOBI text is empty or too large to open safely." }
        require(textRecordCount in 1 until recordCount) { "MOBI text record count is invalid." }

        val encoding = when (u32(record0, 28)) {
            65001 -> Charsets.UTF_8
            1252 -> Charset.forName("windows-1252")
            else -> throw IllegalArgumentException("Unsupported MOBI text encoding.")
        }
        val extraDataFlags = if (record0.size >= 244) u16(record0, 242) else 0
        val text = ByteArrayOutputStream(declaredTextLength.coerceAtMost(MAX_TEXT_BYTES))
        for (recordIndex in 1..textRecordCount) {
            val start = offsets[recordIndex]
            val end = if (recordIndex + 1 < offsets.size) offsets[recordIndex + 1] else bytes.size
            val contentEnd = stripTrailingData(bytes, start, end, extraDataFlags)
            require(contentEnd >= start) { "MOBI text record metadata is invalid." }
            val decoded = when (compression) {
                COMPRESSION_NONE -> bytes.copyOfRange(start, contentEnd)
                else -> decompressPalmDoc(bytes, start, contentEnd)
            }
            require(text.size() + decoded.size <= MAX_TEXT_BYTES) { "MOBI expands beyond the safe text limit." }
            text.write(decoded)
        }

        val decodedText = text.toByteArray()
            .copyOf(declaredTextLength.coerceAtMost(text.size()))
            .toString(encoding)
            .replace("\u0000", "")
            .trim()
        require(decodedText.isNotBlank()) { "MOBI contains no readable text." }

        val resourceDirectory = sessionDirectory(file)
        val chapters = splitIntoChapters(decodedText)
        return EpubParseResult.Success(
            chapters = chapters,
            resourceBaseUrl = "",
            resourceDirectory = resourceDirectory.absolutePath,
        )
    }

    private fun parseKf8(file: File, pdb: PdbFile, base: Int, firstResource: Int): EpubParseResult {
        val kf8Header = pdb.record(base)
        require(kf8Header.size >= 20 && ascii(kf8Header, 16, 4) == "MOBI") { "This Kindle book's KF8 header is invalid." }
        require(u16(kf8Header, 12) == 0) { DRM_MESSAGE }
        val book = Kf8Reader(pdb, base, firstResource).read()

        val directory = sessionDirectory(file)
        val imagePaths = book.images.mapValues { (number, data) ->
            val name = "images/kf8-%04d.%s".format(number, Kf8Reader.imageExtension(data))
            File(directory, name).apply {
                parentFile?.mkdirs()
                writeBytes(data)
            }
            name
        }
        val chapters = book.parts.mapIndexed { index, part ->
            val html = Kf8Reader.EMBED.replace(part.html) { match ->
                Kf8Reader.decodeBase32(match.groupValues[1])?.let(imagePaths::get).orEmpty()
            }
            val tocTitle = book.toc.filter { it.fileNumber == part.fileNumber }.minByOrNull { it.depth }?.title
            val heading = HEADING_REGEX.find(html)?.groupValues?.getOrNull(1)
                ?.replace(Regex("<[^>]+>"), "")
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                ?.take(120)
            EpubChapter(
                index = index,
                title = tocTitle ?: heading?.takeIf { it.isNotBlank() } ?: "Part ${index + 1}",
                href = "part%04d.html".format(index),
                html = html,
            )
        }
        require(chapters.any { it.html.isNotBlank() }) { "This Kindle book contains no readable text." }
        return EpubParseResult.Success(
            chapters = chapters,
            resourceBaseUrl = directory.toURI().toString(),
            resourceDirectory = directory.absolutePath,
            toc = book.toc.map { entry ->
                EpubTocEntry(entry.title, entry.fileNumber.coerceIn(0, chapters.lastIndex), depth = entry.depth)
            },
        )
    }

    /** EXTH 121 in a joint .mobi names the record holding the KF8 header; null when there is none. */
    private fun kf8Boundary(record0: ByteArray, pdb: PdbFile): Int? {
        if (record0.size < 0x84 || u32(record0, 0x80) and EXTH_PRESENT == 0) return null
        val exth = 16 + u32(record0, 20)
        if (exth + 12 > record0.size || ascii(record0, exth, 4) != "EXTH") return null
        var position = exth + 12
        repeat(u32(record0, exth + 8)) {
            if (position + 8 > record0.size) return null
            val type = u32(record0, position)
            val length = u32(record0, position + 4)
            if (length < 8 || position + length > record0.size) return null
            if (type == EXTH_KF8_BOUNDARY && length == 12) {
                val boundary = u32(record0, position + 8)
                val header = boundary.takeIf { it in 1 until pdb.count }?.let(pdb::record) ?: return null
                return boundary.takeIf { header.size >= 40 && ascii(header, 16, 4) == "MOBI" && u32(header, 36) >= 8 }
            }
            position += length
        }
        return null
    }

    private fun splitIntoChapters(html: String): List<EpubChapter> {
        val normalized = html
            .replace(Regex("(?is)<mbp:pagebreak[^>]*>"), "<hr>")
            .replace(Regex("(?is)<img\\b[^>]*recindex[^>]*>"), "")
        val chunks = mutableListOf<String>()
        var cursor = 0
        while (cursor < normalized.length) {
            val hardEnd = (cursor + MAX_CHAPTER_CHARS).coerceAtMost(normalized.length)
            val end = if (hardEnd < normalized.length) {
                val paragraph = normalized.lastIndexOf("</p>", hardEnd, ignoreCase = true)
                if (paragraph > cursor + MIN_CHAPTER_CHARS) paragraph + 4 else hardEnd
            } else {
                hardEnd
            }
            chunks += normalized.substring(cursor, end)
            cursor = end
        }
        return chunks.mapIndexed { index, chunk ->
            val heading = HEADING_REGEX.find(chunk)?.groupValues?.getOrNull(1)
                ?.replace(Regex("<[^>]+>"), "")
                ?.trim()
                ?.take(120)
            EpubChapter(
                index = index,
                title = heading?.takeIf { it.isNotBlank() } ?: "Part ${index + 1}",
                href = "part-${index + 1}.html",
                html = chunk,
            )
        }
    }

    private fun sessionDirectory(file: File): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${file.canonicalPath}:${file.lastModified()}:${file.length()}".toByteArray())
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return File(filesDirectory, "mobi_sessions/$digest").apply { mkdirs() }.canonicalFile
    }

    companion object {
        private const val PDB_HEADER_SIZE = 78
        private const val PDB_RECORD_ENTRY_SIZE = 8
        private const val COMPRESSION_NONE = 1
        private const val COMPRESSION_PALMDOC = 2
        private const val COMPRESSION_HUFFDIC = 17_480
        private const val MAX_FILE_BYTES = 64L * 1024L * 1024L
        private const val MAX_TEXT_BYTES = 32 * 1024 * 1024
        private const val MAX_RECORDS = 8_192
        private const val MAX_CHAPTER_CHARS = 160_000
        private const val MIN_CHAPTER_CHARS = 40_000
        private val HEADING_REGEX = Regex("(?is)<h[1-3]\\b[^>]*>(.*?)</h[1-3]>")
        private const val EXTH_PRESENT = 0x40
        private const val EXTH_KF8_BOUNDARY = 121
        internal const val DRM_MESSAGE =
            "This Kindle book is DRM-protected, so it can't be opened. Forge & Fable doesn't remove DRM; " +
                "use a DRM-free EPUB, AZW3 or MOBI copy instead."

        internal fun decompressPalmDoc(input: ByteArray, start: Int = 0, end: Int = input.size): ByteArray {
            require(start in 0..end && end <= input.size) { "Invalid PalmDOC record bounds." }
            // A plain growable buffer: back-references read bytes already
            // written, and copying the whole output out of a stream to reach
            // them made every reference cost as much as the record so far.
            var output = ByteArray(((end - start) * 2).coerceAtLeast(16))
            var size = 0
            fun append(value: Int) {
                require(size < MAX_TEXT_BYTES) { "PalmDOC record expands beyond the safe limit." }
                if (size == output.size) output = output.copyOf(output.size * 2)
                output[size++] = value.toByte()
            }
            var index = start
            while (index < end) {
                val value = input[index++].toInt() and 0xff
                when {
                    value == 0 || value in 0x09..0x7f -> append(value)
                    value in 1..8 -> {
                        require(index + value <= end) { "PalmDOC literal run is truncated." }
                        repeat(value) { append(input[index++].toInt()) }
                    }
                    value in 0x80..0xbf -> {
                        require(index < end) { "PalmDOC back-reference is truncated." }
                        val pair = ((value and 0x3f) shl 8) or (input[index++].toInt() and 0xff)
                        val distance = pair ushr 3
                        val length = (pair and 0x07) + 3
                        require(distance in 1..size) { "PalmDOC back-reference is invalid." }
                        // Byte by byte on purpose: the source may overlap the
                        // bytes being written, which is how runs are encoded.
                        repeat(length) { append(output[size - distance].toInt()) }
                    }
                    else -> {
                        append(' '.code)
                        append(value xor 0x80)
                    }
                }
            }
            return output.copyOf(size)
        }

        internal fun stripTrailingData(
            bytes: ByteArray,
            start: Int,
            end: Int,
            extraDataFlags: Int,
        ): Int {
            var contentEnd = end
            var flags = extraDataFlags ushr 1
            while (flags != 0) {
                if (flags and 1 != 0) {
                    val size = backwardVarInt(bytes, start, contentEnd)
                    require(size in 1..(contentEnd - start)) { "Invalid MOBI trailing data size." }
                    contentEnd -= size
                }
                flags = flags ushr 1
            }
            if (extraDataFlags and 1 != 0) {
                require(contentEnd > start) { "Invalid MOBI multibyte overlap." }
                val overlap = (bytes[contentEnd - 1].toInt() and 0x03) + 1
                require(overlap <= contentEnd - start) { "Invalid MOBI multibyte overlap size." }
                contentEnd -= overlap
            }
            return contentEnd
        }

        private fun backwardVarInt(bytes: ByteArray, start: Int, end: Int): Int {
            var value = 0
            var shift = 0
            var index = end - 1
            while (index >= start && shift <= 28) {
                val current = bytes[index--].toInt() and 0xff
                value = value or ((current and 0x7f) shl shift)
                if (current and 0x80 != 0) return value
                shift += 7
            }
            throw IllegalArgumentException("Invalid MOBI trailing-data integer.")
        }

        private fun u16(bytes: ByteArray, offset: Int): Int {
            require(offset >= 0 && offset + 2 <= bytes.size) { "MOBI field is truncated." }
            return ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)
        }

        private fun u32(bytes: ByteArray, offset: Int): Int {
            require(offset >= 0 && offset + 4 <= bytes.size) { "MOBI field is truncated." }
            val value = ((bytes[offset].toLong() and 0xff) shl 24) or
                ((bytes[offset + 1].toLong() and 0xff) shl 16) or
                ((bytes[offset + 2].toLong() and 0xff) shl 8) or
                (bytes[offset + 3].toLong() and 0xff)
            require(value <= Int.MAX_VALUE) { "MOBI field is too large." }
            return value.toInt()
        }

        private fun ascii(bytes: ByteArray, offset: Int, length: Int): String {
            require(offset >= 0 && offset + length <= bytes.size) { "MOBI signature is truncated." }
            return String(bytes, offset, length, Charsets.US_ASCII)
        }
    }
}
