package com.forgeandfable.domain.mobi

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * Reads the KF8 (AZW3) half of a Kindle book: the format Amazon introduced
 * after MOBI6, also found inside "joint" .mobi files next to a MOBI6 copy.
 *
 * KF8 stores the book's XHTML files as one decompressed text stream. The
 * skeleton index holds each file's outer markup, and the fragment index holds
 * the pieces of body to insert into it; putting them back together gives the
 * original files. Images are separate records referenced as
 * `kindle:embed:XXXX`, and the NCX index holds the table of contents.
 *
 * Layout follows the format as Calibre and KindleUnpack read it. DRM-protected
 * books are rejected before this is reached; nothing here decrypts.
 */
internal class Kf8Reader(
    private val pdb: PdbFile,
    /** Record index of the KF8 header: 0 for an .azw3, the EXTH 121 boundary for a joint .mobi. */
    private val base: Int,
    /** Absolute record index of the first image, which `kindle:embed:0001` names. */
    private val firstResource: Int,
) {
    data class Part(val fileNumber: Int, val html: String)

    data class TocEntry(val title: String, val fileNumber: Int, val depth: Int)

    data class Book(
        val parts: List<Part>,
        val toc: List<TocEntry>,
        /** Image bytes by `kindle:embed` number (1-based). */
        val images: Map<Int, ByteArray>,
    )

    private val header = pdb.record(base)

    fun read(): Book {
        val compression = u16(header, 0)
        require(compression == COMPRESSION_NONE || compression == COMPRESSION_PALMDOC) {
            if (compression == COMPRESSION_HUFFDIC) {
                "This Kindle book uses HuffDic compression, which is not supported yet."
            } else {
                "Unsupported Kindle compression type: $compression."
            }
        }
        val encoding = when (u32(header, 28)) {
            65001 -> Charsets.UTF_8
            1252 -> Charset.forName("windows-1252")
            else -> throw IllegalArgumentException("Unsupported Kindle text encoding.")
        }
        val text = decompressText(compression)
        val flows = flows(text)
        val flow = flows.first()

        val skeletons = readIndex(relativeIndex(OFFSET_SKELETON_INDEX), encoding).entries.map { (_, tags) ->
            Skeleton(
                fragmentCount = tags.value(1, 0),
                start = tags.value(6, 0),
                length = tags.value(6, 1),
            )
        }
        require(skeletons.isNotEmpty()) { "This Kindle book has no readable parts." }
        val fragmentIndex = readIndex(relativeIndex(OFFSET_FRAGMENT_INDEX), encoding)
        val fragments = fragmentIndex.entries.map { (label, tags) ->
            Fragment(
                insertPosition = label.trim().toIntOrNull()
                    ?: throw IllegalArgumentException("Kindle fragment table is invalid."),
                fileNumber = tags.value(3, 0),
                length = tags.value(6, 1),
            )
        }

        val parts = assembleParts(flow, skeletons, fragments).mapIndexed { number, bytes ->
            Part(number, inlineSvgFlows(String(bytes, encoding), flows, encoding))
        }
        val toc = readToc(encoding, fragments)
        val images = collectImages(parts.joinToString("") { it.html })
        return Book(parts, toc, images)
    }

    // ── Text ────────────────────────────────────────────────────

    private fun decompressText(compression: Int): ByteArray {
        val declaredLength = u32(header, 4)
        val recordCount = u16(header, 8)
        require(declaredLength in 1..MAX_TEXT_BYTES) { "Kindle text is empty or too large to open safely." }
        require(recordCount in 1 until pdb.count - base) { "Kindle text record count is invalid." }
        val trailingFlags = if (header.size >= OFFSET_TRAILING_FLAGS + 2) u16(header, OFFSET_TRAILING_FLAGS) else 0
        val out = ByteArrayOutputStream(declaredLength)
        for (index in base + 1..base + recordCount) {
            val (start, end) = pdb.bounds(index)
            val contentEnd = Mobi6Parser.stripTrailingData(pdb.bytes, start, end, trailingFlags)
            val decoded = if (compression == COMPRESSION_NONE) {
                pdb.bytes.copyOfRange(start, contentEnd)
            } else {
                Mobi6Parser.decompressPalmDoc(pdb.bytes, start, contentEnd)
            }
            require(out.size() + decoded.size <= MAX_TEXT_BYTES) { "Kindle text expands beyond the safe limit." }
            out.write(decoded)
        }
        val bytes = out.toByteArray()
        return if (bytes.size > declaredLength) bytes.copyOf(declaredLength) else bytes
    }

    /** The FDST table's flows: 0 is the book's XHTML; later ones are CSS and SVG. */
    private fun flows(text: ByteArray): List<ByteArray> {
        val fdst = relativeIndexOrNull(OFFSET_FDST_INDEX) ?: return listOf(text)
        if (u32(header, OFFSET_FDST_COUNT) <= 1) return listOf(text)
        val record = pdb.record(fdst)
        require(ascii(record, 0, 4) == "FDST") { "Kindle flow table is invalid." }
        val sections = u32(record, 8)
        require(sections in 1..MAX_FLOWS) { "Kindle flow table is invalid." }
        return (0 until sections).map { section ->
            val start = u32(record, 12 + section * 8)
            val end = u32(record, 16 + section * 8)
            require(start in 0..end && end <= text.size) { "Kindle flow table is out of range." }
            text.copyOfRange(start, end)
        }
    }

    /**
     * Calibre and Kindle tools often wrap a cover or illustration in an SVG
     * flow shown with `<img src="kindle:flow:…?mime=image/svg+xml">`. An SVG
     * loaded through `<img>` cannot fetch the raster it wraps, so the SVG goes
     * into the page itself; its `kindle:embed` image is then extracted like any other.
     */
    private fun inlineSvgFlows(html: String, flows: List<ByteArray>, encoding: Charset): String =
        SVG_FLOW_IMAGE.replace(html) { match ->
            val flow = decodeBase32(match.groupValues[1])?.let(flows::getOrNull) ?: return@replace ""
            String(flow, encoding)
                .replace(XML_PROLOG, "")
                .replace(DOCTYPE, "")
                .trim()
                .takeIf { it.startsWith("<svg", ignoreCase = true) }
                .orEmpty()
        }

    /**
     * Rebuilds each file from its skeleton by inserting its fragments, in
     * order, at their insert positions. Fragment text follows its skeleton in
     * the flow.
     */
    private fun assembleParts(flow: ByteArray, skeletons: List<Skeleton>, fragments: List<Fragment>): List<ByteArray> {
        var next = 0
        return skeletons.map { skeleton ->
            require(skeleton.start >= 0 && skeleton.length >= 0 && skeleton.start + skeleton.length <= flow.size) {
                "Kindle skeleton is out of range."
            }
            var cursor = skeleton.start + skeleton.length
            var assembled = flow.copyOfRange(skeleton.start, cursor)
            repeat(skeleton.fragmentCount) {
                val fragment = fragments.getOrNull(next++)
                    ?: throw IllegalArgumentException("Kindle fragment table is shorter than its skeletons.")
                require(fragment.length >= 0 && cursor + fragment.length <= flow.size) {
                    "Kindle fragment is out of range."
                }
                val insertAt = fragment.insertPosition - skeleton.start
                require(insertAt in 0..assembled.size) { "Kindle fragment insert position is invalid." }
                val piece = flow.copyOfRange(cursor, cursor + fragment.length)
                assembled = assembled.copyOfRange(0, insertAt) + piece + assembled.copyOfRange(insertAt, assembled.size)
                cursor += fragment.length
            }
            assembled
        }
    }

    // ── Contents ────────────────────────────────────────────────

    private fun readToc(encoding: Charset, fragments: List<Fragment>): List<TocEntry> {
        val ncx = relativeIndexOrNull(OFFSET_NCX_INDEX) ?: return emptyList()
        val index = runCatching { readIndex(ncx, encoding) }.getOrNull() ?: return emptyList()
        val nodes = index.entries.map { it.second }
        // Entries are stored level by level; tag 21 names each one's parent.
        // Walk the tree depth-first to get reading order back.
        val children = nodes.indices.groupBy { nodes[it][21]?.firstOrNull() ?: -1 }
        val ordered = mutableListOf<Int>()
        fun visit(parent: Int, depth: Int) {
            if (depth > MAX_TOC_DEPTH) return
            children[parent].orEmpty().forEach { child ->
                ordered += child
                visit(child, depth + 1)
            }
        }
        visit(-1, 0)
        return ordered.mapNotNull { position ->
            val tags = nodes[position]
            val title = tags[3]?.firstOrNull()?.let(index.strings::get)?.trim().orEmpty()
            // Tag 6 is the "pos:fid" form: a fragment and an offset into it.
            val fileNumber = tags[6]?.firstOrNull()?.let { fid -> fragments.getOrNull(fid)?.fileNumber }
                ?: return@mapNotNull null
            if (title.isEmpty()) return@mapNotNull null
            TocEntry(title, fileNumber, depth = tags[4]?.firstOrNull() ?: 0)
        }
    }

    // ── Images ──────────────────────────────────────────────────

    private fun collectImages(html: String): Map<Int, ByteArray> =
        EMBED.findAll(html)
            .mapNotNull { decodeBase32(it.groupValues[1]) }
            .distinct()
            .mapNotNull { number ->
                val record = firstResource + number - 1
                if (number < 1 || record !in 0 until pdb.count) return@mapNotNull null
                pdb.record(record).takeIf { imageExtension(it) != null }?.let { number to it }
            }
            .toMap()

    // ── INDX ────────────────────────────────────────────────────

    private class Index(val entries: List<Pair<String, Map<Int, List<Int>>>>, val strings: Map<Int, String>)

    private fun Map<Int, List<Int>>.value(tag: Int, position: Int): Int =
        get(tag)?.getOrNull(position) ?: throw IllegalArgumentException("Kindle index entry is missing tag $tag.")

    /**
     * Reads an INDX table: a header record with the TAGX tag layout, then data
     * records whose IDXT lists each entry's offset. Each entry is a label
     * followed by control bytes and variable-width tag values. String values
     * live in CNCX records after the data records.
     */
    private fun readIndex(headerIndex: Int, encoding: Charset): Index {
        val indexHeader = pdb.record(headerIndex)
        require(ascii(indexHeader, 0, 4) == "INDX") { "Kindle index is invalid." }
        val dataRecords = u32(indexHeader, 24)
        val cncxRecords = u32(indexHeader, 52)
        require(dataRecords in 1..MAX_INDEX_RECORDS && cncxRecords in 0..MAX_INDEX_RECORDS) {
            "Kindle index is too large."
        }
        val tagx = u32(indexHeader, 180)
        require(ascii(indexHeader, tagx, 4) == "TAGX") { "Kindle index tag table is missing." }
        val tagTableEnd = tagx + u32(indexHeader, tagx + 4)
        val controlByteCount = u32(indexHeader, tagx + 8)
        val tags = (tagx + 12 until tagTableEnd step 4).map { at ->
            TagDefinition(
                tag = indexHeader[at].toInt() and 0xff,
                valuesPerEntry = indexHeader[at + 1].toInt() and 0xff,
                mask = indexHeader[at + 2].toInt() and 0xff,
                endOfControlByte = indexHeader[at + 3].toInt() and 0xff == 1,
            )
        }

        val entries = mutableListOf<Pair<String, Map<Int, List<Int>>>>()
        for (recordIndex in headerIndex + 1..headerIndex + dataRecords) {
            val record = pdb.record(recordIndex)
            require(ascii(record, 0, 4) == "INDX") { "Kindle index record is invalid." }
            val idxt = u32(record, 20)
            val count = u32(record, 24)
            require(ascii(record, idxt, 4) == "IDXT") { "Kindle index offsets are missing." }
            val positions = (0 until count).map { u16(record, idxt + 4 + 2 * it) } + idxt
            for (entry in 0 until count) {
                val start = positions[entry]
                val end = positions[entry + 1]
                require(start in 0..end && end <= record.size) { "Kindle index entry is out of range." }
                val labelLength = record[start].toInt() and 0xff
                require(start + 1 + labelLength <= end) { "Kindle index label is truncated." }
                val label = String(record, start + 1, labelLength, encoding)
                entries += label to readTags(record, start + 1 + labelLength, end, controlByteCount, tags)
            }
        }

        val strings = mutableMapOf<Int, String>()
        for (n in 0 until cncxRecords) {
            val record = pdb.record(headerIndex + dataRecords + 1 + n)
            var position = 0
            while (position < record.size) {
                // Records end in zero padding, which never closes a value.
                val (length, consumed) = runCatching { forwardVarInt(record, position, record.size) }
                    .getOrNull() ?: break
                if (length == 0) break
                val start = position + consumed
                if (start + length > record.size) break
                strings[n * 0x10000 + position] = String(record, start, length, encoding)
                position = start + length
            }
        }
        return Index(entries, strings)
    }

    private data class TagDefinition(val tag: Int, val valuesPerEntry: Int, val mask: Int, val endOfControlByte: Boolean)

    private fun readTags(
        record: ByteArray,
        from: Int,
        end: Int,
        controlByteCount: Int,
        tags: List<TagDefinition>,
    ): Map<Int, List<Int>> {
        require(from + controlByteCount <= end) { "Kindle index entry is truncated." }
        var controlByte = from
        var cursor = from + controlByteCount
        // First pass: how many values (or bytes of values) each present tag has.
        val present = mutableListOf<Triple<TagDefinition, Int?, Int?>>()
        for (tag in tags) {
            if (tag.endOfControlByte) {
                controlByte += 1
                continue
            }
            require(controlByte < from + controlByteCount) { "Kindle index control bytes are invalid." }
            var value = record[controlByte].toInt() and 0xff and tag.mask
            if (value == 0) continue
            if (value == tag.mask && Integer.bitCount(tag.mask) > 1) {
                val (byteCount, consumed) = forwardVarInt(record, cursor, end)
                cursor += consumed
                present += Triple(tag, null, byteCount)
            } else {
                var mask = tag.mask
                while (mask and 1 == 0) {
                    mask = mask ushr 1
                    value = value ushr 1
                }
                present += Triple(tag, value, null)
            }
        }
        // Second pass: read the values themselves.
        val result = mutableMapOf<Int, List<Int>>()
        for ((tag, valueCount, byteCount) in present) {
            val values = mutableListOf<Int>()
            if (valueCount != null) {
                repeat(valueCount * tag.valuesPerEntry) {
                    val (value, consumed) = forwardVarInt(record, cursor, end)
                    cursor += consumed
                    values += value
                }
            } else {
                val stop = cursor + (byteCount ?: 0)
                while (cursor < stop) {
                    val (value, consumed) = forwardVarInt(record, cursor, end)
                    cursor += consumed
                    values += value
                }
            }
            result[tag.tag] = values
        }
        return result
    }

    // ── Plumbing ────────────────────────────────────────────────

    private data class Skeleton(val fragmentCount: Int, val start: Int, val length: Int)

    private data class Fragment(val insertPosition: Int, val fileNumber: Int, val length: Int)

    private fun relativeIndexOrNull(offset: Int): Int? {
        if (header.size < offset + 4) return null
        val raw = (0 until 4).fold(0L) { acc, i -> (acc shl 8) or (header[offset + i].toLong() and 0xffL) }
        if (raw == NULL_INDEX) return null
        val absolute = base + raw
        require(absolute >= 0 && absolute < pdb.count) { "Kindle index points outside the book." }
        return absolute.toInt()
    }

    private fun relativeIndex(offset: Int): Int =
        relativeIndexOrNull(offset) ?: throw IllegalArgumentException("This Kindle book has no KF8 index.")

    companion object {
        private const val COMPRESSION_NONE = 1
        private const val COMPRESSION_PALMDOC = 2
        private const val COMPRESSION_HUFFDIC = 17_480
        private const val MAX_TEXT_BYTES = 32 * 1024 * 1024
        private const val MAX_INDEX_RECORDS = 4_096
        private const val MAX_TOC_DEPTH = 16
        private const val MAX_FLOWS = 4_096
        private val SVG_FLOW_IMAGE =
            Regex("""(?i)<img\b[^>]*?\bsrc="kindle:flow:([0-9A-Va-v]{4})\?mime=image/svg\+xml"[^>]*>""")
        private val XML_PROLOG = Regex("""(?s)<\?xml.*?\?>""")
        private val DOCTYPE = Regex("""(?is)<!DOCTYPE.*?>""")
        private const val NULL_INDEX = 0xFFFF_FFFFL
        private const val OFFSET_FDST_INDEX = 0xC0
        private const val OFFSET_FDST_COUNT = 0xC4
        private const val OFFSET_TRAILING_FLAGS = 0xF2
        private const val OFFSET_NCX_INDEX = 0xF4
        private const val OFFSET_FRAGMENT_INDEX = 0xF8
        private const val OFFSET_SKELETON_INDEX = 0xFC

        /** `kindle:embed:0001?mime=image/png` in src or xlink:href. */
        val EMBED = Regex("""kindle:embed:([0-9A-Va-v]{4})(?:\?mime=[\w/+.-]+)?""")

        /** Base-32 with digits 0-9 then A-V, as Kindle numbers its resources. */
        fun decodeBase32(text: String): Int? =
            text.fold(0) { acc, char ->
                val digit = Character.digit(char, 32)
                if (digit < 0) return null
                acc * 32 + digit
            }

        fun imageExtension(record: ByteArray): String? = when {
            record.size >= 3 && record[0] == 0xFF.toByte() && record[1] == 0xD8.toByte() -> "jpg"
            record.size >= 8 && record[0] == 0x89.toByte() && ascii(record, 1, 3) == "PNG" -> "png"
            record.size >= 4 && ascii(record, 0, 4) == "GIF8" -> "gif"
            record.size >= 2 && ascii(record, 0, 2) == "BM" -> "bmp"
            else -> null
        }

        /** A forward variable-width integer: seven bits per byte, the last byte flagged by its high bit. */
        fun forwardVarInt(bytes: ByteArray, start: Int, end: Int): Pair<Int, Int> {
            var value = 0
            var index = start
            while (index < end && index - start < 4) {
                val current = bytes[index++].toInt() and 0xff
                value = (value shl 7) or (current and 0x7f)
                if (current and 0x80 != 0) return value to (index - start)
            }
            throw IllegalArgumentException("Kindle index value is truncated.")
        }

        fun u16(bytes: ByteArray, offset: Int): Int {
            require(offset >= 0 && offset + 2 <= bytes.size) { "Kindle field is truncated." }
            return ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)
        }

        fun u32(bytes: ByteArray, offset: Int): Int {
            require(offset >= 0 && offset + 4 <= bytes.size) { "Kindle field is truncated." }
            val value = ((bytes[offset].toLong() and 0xff) shl 24) or
                ((bytes[offset + 1].toLong() and 0xff) shl 16) or
                ((bytes[offset + 2].toLong() and 0xff) shl 8) or
                (bytes[offset + 3].toLong() and 0xff)
            require(value <= Int.MAX_VALUE) { "Kindle field is too large." }
            return value.toInt()
        }

        fun ascii(bytes: ByteArray, offset: Int, length: Int): String {
            require(offset >= 0 && offset + length <= bytes.size) { "Kindle signature is truncated." }
            return String(bytes, offset, length, Charsets.US_ASCII)
        }
    }
}

/** A Palm database: the container MOBI, AZW3 and joint files share. */
internal class PdbFile(val bytes: ByteArray, private val offsets: List<Int>) {
    val count: Int get() = offsets.size

    fun bounds(index: Int): Pair<Int, Int> {
        require(index in offsets.indices) { "Kindle record $index is missing." }
        val end = if (index + 1 < offsets.size) offsets[index + 1] else bytes.size
        return offsets[index] to end
    }

    fun record(index: Int): ByteArray = bounds(index).let { (start, end) -> bytes.copyOfRange(start, end) }
}
