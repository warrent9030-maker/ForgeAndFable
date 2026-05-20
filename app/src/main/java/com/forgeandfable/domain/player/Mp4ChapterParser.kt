package com.forgeandfable.domain.player

import java.io.File
import java.io.RandomAccessFile

/**
 * Small MP4/M4B chapter reader for common audiobook chapter layouts.
 *
 * Media3 exposes ID3 `CHAP` frames, but many M4B audiobooks store chapters in
 * MP4 atoms instead. This parser walks the MP4 atom tree without reading media
 * payloads into memory, then decodes Nero `chpl` chapters or QuickTime text
 * track chapters referenced by `tref/chap`.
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
                val parsed = parseAtoms(input, start = 0L, end = input.length())
                parsed.chplChapters.ifEmpty {
                    parseChapterTracks(input, parsed.tracks)
                }
                    .distinctBy { it.startMs to it.title }
                    .sortedBy { it.startMs }
            }
        }.getOrElse { emptyList() }
    }

    private fun parseAtoms(input: RandomAccessFile, start: Long, end: Long): ParsedMp4 {
        val parsed = ParsedMp4()
        var position = start
        while (position + ATOM_HEADER_SIZE <= end) {
            val atom = readAtom(input, position, end) ?: break
            val atomSize = atom.size
            val type = atom.type
            if (atomSize < atom.headerSize || position + atomSize > end) break

            val payloadStart = position + atom.headerSize
            val payloadEnd = position + atomSize
            when {
                type == "chpl" -> parsed.chplChapters += parseChpl(input, payloadStart, payloadEnd)
                type == "trak" -> parsed.tracks += parseTrack(input, payloadStart, payloadEnd)
                type in containerAtoms -> {
                    val childStart = if (type == "meta") {
                        (payloadStart + FULL_BOX_HEADER_SIZE).coerceAtMost(payloadEnd)
                    } else {
                        payloadStart
                    }
                    val child = parseAtoms(input, childStart, payloadEnd)
                    parsed.chplChapters += child.chplChapters
                    parsed.tracks += child.tracks
                }
            }
            position += atomSize
        }
        return parsed
    }

    private fun parseTrack(input: RandomAccessFile, start: Long, end: Long): TrackInfo {
        val track = TrackInfo()
        scanTrackAtoms(input, start, end, track)
        return track
    }

    private fun scanTrackAtoms(input: RandomAccessFile, start: Long, end: Long, track: TrackInfo) {
        var position = start
        while (position + ATOM_HEADER_SIZE <= end) {
            val atom = readAtom(input, position, end) ?: break
            if (atom.size < atom.headerSize || position + atom.size > end) break

            val payloadStart = position + atom.headerSize
            val payloadEnd = position + atom.size
            when (atom.type) {
                "tkhd" -> track.id = parseTkhd(input, payloadStart, payloadEnd)
                "mdhd" -> track.timescale = parseMdhdTimescale(input, payloadStart, payloadEnd)
                "hdlr" -> track.handler = parseHdlr(input, payloadStart, payloadEnd)
                "stts" -> track.timeToSamples = parseStts(input, payloadStart, payloadEnd)
                "stsz" -> track.sampleSizes = parseStsz(input, payloadStart, payloadEnd)
                "stco" -> track.chunkOffsets = parseStco(input, payloadStart, payloadEnd, wide = false)
                "co64" -> track.chunkOffsets = parseStco(input, payloadStart, payloadEnd, wide = true)
                "stsc" -> track.sampleToChunks = parseStsc(input, payloadStart, payloadEnd)
                "chap" -> track.chapterTrackIds += parseChapTrackIds(input, payloadStart, payloadEnd)
                else -> if (atom.type in containerAtoms || atom.type == "tref") {
                    val childStart = if (atom.type == "meta") {
                        (payloadStart + FULL_BOX_HEADER_SIZE).coerceAtMost(payloadEnd)
                    } else {
                        payloadStart
                    }
                    scanTrackAtoms(input, childStart, payloadEnd, track)
                }
            }
            position += atom.size
        }
    }

    private fun parseChapterTracks(input: RandomAccessFile, tracks: List<TrackInfo>): List<PlayerChapter> {
        val referencedChapterTrackIds = tracks.flatMap { it.chapterTrackIds }.toSet()
        val chapterTracks = tracks.filter { track ->
            track.id != null && track.id in referencedChapterTrackIds
        }.ifEmpty {
            tracks.filter { track ->
                track.handler in textHandlers && track.sampleSizes.size > 1
            }
        }

        return chapterTracks.flatMap { track ->
            val timescale = track.timescale?.takeIf { it > 0 } ?: return@flatMap emptyList()
            val starts = track.sampleStartTimesMs(timescale)
            val samples = track.sampleLocations()
            samples.mapIndexedNotNull { index, sample ->
                val startMs = starts.getOrNull(index) ?: return@mapIndexedNotNull null
                if (sample.offset < 0 || sample.size <= 0 || sample.size > MAX_CHAPTER_SAMPLE_BYTES) {
                    return@mapIndexedNotNull null
                }
                val title = readChapterSample(input, sample.offset, sample.size)
                    .ifBlank { "Chapter ${index + 1}" }
                PlayerChapter(title = title, startMs = startMs)
            }
        }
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

    private fun parseTkhd(input: RandomAccessFile, start: Long, end: Long): Int? {
        if (end - start < 24) return null
        input.seek(start)
        val version = input.readUnsignedByte()
        input.skipBytes(3)
        return if (version == 1) {
            if (end - start < 36) return null
            input.skipBytes(16)
            input.readInt()
        } else {
            input.skipBytes(8)
            input.readInt()
        }
    }

    private fun parseMdhdTimescale(input: RandomAccessFile, start: Long, end: Long): Int? {
        if (end - start < 16) return null
        input.seek(start)
        val version = input.readUnsignedByte()
        input.skipBytes(3)
        return if (version == 1) {
            if (end - start < 28) return null
            input.skipBytes(16)
            input.readInt()
        } else {
            input.skipBytes(8)
            input.readInt()
        }
    }

    private fun parseHdlr(input: RandomAccessFile, start: Long, end: Long): String? {
        if (end - start < 12) return null
        input.seek(start + FULL_BOX_HEADER_SIZE + 4)
        return input.readAscii(4)
    }

    private fun parseStts(input: RandomAccessFile, start: Long, end: Long): List<TimeToSample> {
        if (end - start < 8) return emptyList()
        input.seek(start + FULL_BOX_HEADER_SIZE)
        val count = input.readInt().coerceIn(0, MAX_TABLE_ENTRIES)
        return buildList {
            repeat(count) {
                if (input.filePointer + 8 <= end) {
                    add(TimeToSample(input.readInt(), input.readInt()))
                }
            }
        }
    }

    private fun parseStsz(input: RandomAccessFile, start: Long, end: Long): List<Int> {
        if (end - start < 12) return emptyList()
        input.seek(start + FULL_BOX_HEADER_SIZE)
        val defaultSampleSize = input.readInt()
        val count = input.readInt().coerceIn(0, MAX_TABLE_ENTRIES)
        if (defaultSampleSize > 0) return List(count) { defaultSampleSize }
        return buildList {
            repeat(count) {
                if (input.filePointer + 4 <= end) {
                    add(input.readInt())
                }
            }
        }
    }

    private fun parseStco(input: RandomAccessFile, start: Long, end: Long, wide: Boolean): List<Long> {
        if (end - start < 8) return emptyList()
        input.seek(start + FULL_BOX_HEADER_SIZE)
        val count = input.readInt().coerceIn(0, MAX_TABLE_ENTRIES)
        val entrySize = if (wide) 8 else 4
        return buildList {
            repeat(count) {
                if (input.filePointer + entrySize <= end) {
                    add(if (wide) input.readLong() else input.readUnsignedInt())
                }
            }
        }
    }

    private fun parseStsc(input: RandomAccessFile, start: Long, end: Long): List<SampleToChunk> {
        if (end - start < 8) return emptyList()
        input.seek(start + FULL_BOX_HEADER_SIZE)
        val count = input.readInt().coerceIn(0, MAX_TABLE_ENTRIES)
        return buildList {
            repeat(count) {
                if (input.filePointer + 12 <= end) {
                    add(
                        SampleToChunk(
                            firstChunk = input.readInt(),
                            samplesPerChunk = input.readInt(),
                        ),
                    )
                    input.skipBytes(4)
                }
            }
        }.sortedBy { it.firstChunk }
    }

    private fun parseChapTrackIds(input: RandomAccessFile, start: Long, end: Long): List<Int> {
        input.seek(start)
        return buildList {
            while (input.filePointer + 4 <= end) {
                add(input.readInt())
            }
        }
    }

    private fun readChapterSample(input: RandomAccessFile, offset: Long, size: Int): String {
        if (size <= 0) return ""
        val bytes = ByteArray(size)
        input.seek(offset)
        input.readFully(bytes)
        val textBytes = if (bytes.size >= 2) {
            val declaredLength = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
            if (declaredLength > 0 && declaredLength <= bytes.size - 2) {
                bytes.copyOfRange(2, 2 + declaredLength)
            } else {
                bytes
            }
        } else {
            bytes
        }
        return when {
            textBytes.size >= 2 && textBytes[0] == 0xFE.toByte() && textBytes[1] == 0xFF.toByte() ->
                textBytes.copyOfRange(2, textBytes.size).toString(Charsets.UTF_16BE)
            textBytes.size >= 2 && textBytes[0] == 0xFF.toByte() && textBytes[1] == 0xFE.toByte() ->
                textBytes.copyOfRange(2, textBytes.size).toString(Charsets.UTF_16LE)
            else -> textBytes.toString(Charsets.UTF_8)
        }.trim().trim('\u0000')
    }

    private fun TrackInfo.sampleStartTimesMs(timescale: Int): List<Long> {
        val starts = mutableListOf<Long>()
        var currentTime = 0L
        timeToSamples.forEach { entry ->
            repeat(entry.sampleCount.coerceIn(0, MAX_TABLE_ENTRIES)) {
                starts += (currentTime * 1000L) / timescale
                currentTime += entry.sampleDelta
            }
        }
        return starts
    }

    private fun TrackInfo.sampleLocations(): List<SampleLocation> {
        if (sampleSizes.isEmpty() || chunkOffsets.isEmpty()) return emptyList()
        val entries = sampleToChunks.ifEmpty { listOf(SampleToChunk(firstChunk = 1, samplesPerChunk = 1)) }
        val locations = mutableListOf<SampleLocation>()
        var sampleIndex = 0
        chunkOffsets.forEachIndexed { chunkIndexZero, chunkOffset ->
            val chunkNumber = chunkIndexZero + 1
            val entry = entries.lastOrNull { it.firstChunk <= chunkNumber } ?: entries.first()
            var offset = chunkOffset
            repeat(entry.samplesPerChunk.coerceAtLeast(0)) {
                val size = sampleSizes.getOrNull(sampleIndex) ?: return@forEachIndexed
                if (size <= 0) {
                    sampleIndex += 1
                    return@repeat
                }
                locations += SampleLocation(offset, size)
                offset += size
                sampleIndex += 1
            }
        }
        return locations
    }

    private fun readAtom(input: RandomAccessFile, position: Long, end: Long): Atom? {
        if (position + ATOM_HEADER_SIZE > end) return null
        input.seek(position)
        val size32 = input.readUnsignedInt()
        val type = input.readAscii(4)
        var headerSize = ATOM_HEADER_SIZE
        val atomSize = when (size32) {
            0L -> end - position
            1L -> {
                headerSize = EXTENDED_ATOM_HEADER_SIZE
                input.readLong()
            }
            else -> size32
        }
        return Atom(type = type, size = atomSize, headerSize = headerSize)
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

    private data class ParsedMp4(
        val chplChapters: MutableList<PlayerChapter> = mutableListOf(),
        val tracks: MutableList<TrackInfo> = mutableListOf(),
    )

    private data class TrackInfo(
        var id: Int? = null,
        var handler: String? = null,
        var timescale: Int? = null,
        var timeToSamples: List<TimeToSample> = emptyList(),
        var sampleSizes: List<Int> = emptyList(),
        var chunkOffsets: List<Long> = emptyList(),
        var sampleToChunks: List<SampleToChunk> = emptyList(),
        val chapterTrackIds: MutableList<Int> = mutableListOf(),
    )

    private data class TimeToSample(val sampleCount: Int, val sampleDelta: Int)
    private data class SampleToChunk(val firstChunk: Int, val samplesPerChunk: Int)
    private data class SampleLocation(val offset: Long, val size: Int)
    private data class Atom(val type: String, val size: Long, val headerSize: Long)

    private const val ATOM_HEADER_SIZE = 8L
    private const val EXTENDED_ATOM_HEADER_SIZE = 16L
    private const val FULL_BOX_HEADER_SIZE = 4L
    private const val MAX_TABLE_ENTRIES = 100_000
    private const val MAX_CHAPTER_SAMPLE_BYTES = 64 * 1024
    private val textHandlers = setOf("text", "sbtl", "subt")
}
