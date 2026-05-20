package com.forgeandfable.domain.player

import java.io.File
import java.io.RandomAccessFile

/**
 * Small MP4/M4B chapter reader for Nero-style `chpl` atoms.
 *
 * Media3 exposes ID3 `CHAP` frames, but many M4B audiobooks store chapters in
 * MP4 atoms instead. This parser walks the MP4 atom tree without reading media
 * payloads into memory, then decodes `chpl` chapter entries when present.
 */
object Mp4ChapterParser {
    private val containerAtoms = setOf(
        "moov",
        "udta",
        "meta",
        "ilst",
        "trak",
        "mdia",
        "minf",
        "stbl",
        "edts",
    )

    fun parse(file: File): List<PlayerChapter> {
        if (!file.exists() || !file.isFile) return emptyList()
        return runCatching {
            RandomAccessFile(file, "r").use { input ->
                scanAtoms(input, start = 0L, end = input.length())
                    .distinctBy { it.startMs to it.title }
                    .sortedBy { it.startMs }
            }
        }.getOrElse { emptyList() }
    }

    private fun scanAtoms(input: RandomAccessFile, start: Long, end: Long): List<PlayerChapter> {
        val chapters = mutableListOf<PlayerChapter>()
        var position = start
        while (position + ATOM_HEADER_SIZE <= end) {
            input.seek(position)
            val size32 = input.readUnsignedInt()
            val type = input.readAscii(4)
            var headerSize = ATOM_HEADER_SIZE
            val atomSize = when (size32) {
                0L -> {
                    headerSize = ATOM_HEADER_SIZE
                    end - position
                }
                1L -> {
                    headerSize = EXTENDED_ATOM_HEADER_SIZE
                    input.readLong()
                }
                else -> size32
            }
            if (atomSize < headerSize || position + atomSize > end) break

            val payloadStart = position + headerSize
            val payloadEnd = position + atomSize
            when {
                type == "chpl" -> chapters += parseChpl(input, payloadStart, payloadEnd)
                type in containerAtoms -> {
                    val childStart = if (type == "meta") {
                        (payloadStart + FULL_BOX_HEADER_SIZE).coerceAtMost(payloadEnd)
                    } else {
                        payloadStart
                    }
                    chapters += scanAtoms(input, childStart, payloadEnd)
                }
            }
            position += atomSize
        }
        return chapters
    }

    private fun parseChpl(input: RandomAccessFile, start: Long, end: Long): List<PlayerChapter> {
        val payloadSize = (end - start).toInt().coerceAtLeast(0)
        if (payloadSize < 6) return emptyList()
        val payload = ByteArray(payloadSize)
        input.seek(start)
        input.readFully(payload)

        return parseChplPayload(payload, countOffset = 4).ifEmpty {
            parseChplPayload(payload, countOffset = 5)
        }
    }

    private fun parseChplPayload(payload: ByteArray, countOffset: Int): List<PlayerChapter> {
        if (payload.size <= countOffset) return emptyList()
        var offset = countOffset
        val count = payload[offset].toInt() and 0xFF
        offset += 1
        if (count <= 0) return emptyList()

        val chapters = mutableListOf<PlayerChapter>()
        repeat(count) {
            if (offset + 9 > payload.size) return@repeat
            val start100Ns = payload.readUnsignedLong(offset)
            offset += 8
            val titleLength = payload[offset].toInt() and 0xFF
            offset += 1
            if (offset + titleLength > payload.size) return@repeat
            val title = payload.copyOfRange(offset, offset + titleLength)
                .toString(Charsets.UTF_8)
                .trim()
            offset += titleLength
            chapters += PlayerChapter(
                title = title.ifBlank { "Chapter ${chapters.size + 1}" },
                startMs = start100Ns / 10_000L,
            )
        }
        return if (chapters.size == count) chapters else emptyList()
    }

    private fun RandomAccessFile.readUnsignedInt(): Long =
        readInt().toLong() and 0xFFFF_FFFFL

    private fun RandomAccessFile.readAscii(length: Int): String {
        val bytes = ByteArray(length)
        readFully(bytes)
        return bytes.toString(Charsets.US_ASCII)
    }

    private fun ByteArray.readUnsignedLong(offset: Int): Long {
        var value = 0L
        for (index in 0 until 8) {
            value = (value shl 8) or (this[offset + index].toLong() and 0xFF)
        }
        return value
    }

    private const val ATOM_HEADER_SIZE = 8L
    private const val EXTENDED_ATOM_HEADER_SIZE = 16L
    private const val FULL_BOX_HEADER_SIZE = 4L
}
