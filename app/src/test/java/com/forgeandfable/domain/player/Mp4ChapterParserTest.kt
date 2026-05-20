package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class Mp4ChapterParserTest {

    @Test
    fun parsesNeroChplChapters() {
        val file = File.createTempFile("chapters", ".m4b")
        file.writeBytes(
            atom(
                "moov",
                atom(
                    "udta",
                    chpl(
                        chapter("Opening", startMs = 0),
                        chapter("A Problem", startMs = 65_000),
                    ),
                ),
            ),
        )

        val chapters = Mp4ChapterParser.parse(file)

        assertEquals(2, chapters.size)
        assertEquals("Opening", chapters[0].title)
        assertEquals(0L, chapters[0].startMs)
        assertEquals("A Problem", chapters[1].title)
        assertEquals(65_000L, chapters[1].startMs)
    }

    @Test
    fun parsesQuickTimeTextTrackChapters() {
        val file = File.createTempFile("quicktime-chapters", ".m4b")
        val samples = listOf(timedText("Opening"), timedText("A Problem"))
        val mdat = atom("mdat", samples.reduce(ByteArray::plus))
        val ftyp = atom("ftyp", "M4B ".toByteArray(Charsets.US_ASCII))

        val placeholderMoov = quickTimeChapterMoov(chunkOffset = 0)
        val sampleDataOffset = ftyp.size + placeholderMoov.size + 8
        val moov = quickTimeChapterMoov(chunkOffset = sampleDataOffset)
        file.writeBytes(ftyp + moov + mdat)

        val chapters = Mp4ChapterParser.parse(file)

        assertEquals(2, chapters.size)
        assertEquals("Opening", chapters[0].title)
        assertEquals(0L, chapters[0].startMs)
        assertEquals("A Problem", chapters[1].title)
        assertEquals(65_000L, chapters[1].startMs)
    }

    @Test
    fun parsesFallbackTextTrackChaptersWithoutChapReference() {
        val file = File.createTempFile("fallback-text-chapters", ".m4b")
        val samples = listOf(timedText("Intro"), timedText("Chapter 2"))
        val mdat = atom("mdat", samples.reduce(ByteArray::plus))
        val ftyp = atom("ftyp", "M4B ".toByteArray(Charsets.US_ASCII))

        val placeholderMoov = atom("moov", quickTimeTextTrack(chunkOffset = 0, samples = samples))
        val sampleDataOffset = ftyp.size + placeholderMoov.size + 8
        val moov = atom("moov", quickTimeTextTrack(chunkOffset = sampleDataOffset, samples = samples))
        file.writeBytes(ftyp + moov + mdat)

        val chapters = Mp4ChapterParser.parse(file)

        assertEquals(2, chapters.size)
        assertEquals("Intro", chapters[0].title)
        assertEquals(0L, chapters[0].startMs)
        assertEquals("Chapter 2", chapters[1].title)
        assertEquals(65_000L, chapters[1].startMs)
    }

    private fun chpl(vararg chapters: ByteArray): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.write(byteArrayOf(0, 0, 0, 0))
        payload.write(chapters.size)
        chapters.forEach { payload.write(it) }
        return atom("chpl", payload.toByteArray())
    }

    private fun chapter(title: String, startMs: Long): ByteArray {
        val bytes = ByteArrayOutputStream()
        bytes.writeLong(startMs * 10_000L)
        val titleBytes = title.toByteArray(Charsets.UTF_8)
        bytes.write(titleBytes.size)
        bytes.write(titleBytes)
        return bytes.toByteArray()
    }

    private fun quickTimeChapterMoov(chunkOffset: Int): ByteArray =
        atom(
            "moov",
            quickTimeAudioTrack(chapterTrackId = 2) + quickTimeTextTrack(chunkOffset),
        )

    private fun quickTimeAudioTrack(chapterTrackId: Int): ByteArray =
        atom(
            "trak",
            tkhd(trackId = 1) +
                atom(
                    "mdia",
                    mdhd(timescale = 44_100) +
                        hdlr("soun"),
                ) +
                atom(
                    "tref",
                    atom("chap", intBytes(chapterTrackId)),
                ),
        )

    private fun quickTimeTextTrack(
        chunkOffset: Int,
        samples: List<ByteArray> = listOf(timedText("Opening"), timedText("A Problem")),
    ): ByteArray =
        atom(
            "trak",
            tkhd(trackId = 2) +
                atom(
                    "mdia",
                    mdhd(timescale = 1000) +
                        hdlr("text") +
                        atom(
                            "minf",
                            atom(
                                "stbl",
                                    stts(
                                        sampleCount = 1,
                                        sampleDelta = 65_000,
                                        sampleCount2 = 1,
                                        sampleDelta2 = 65_000,
                                    ) +
                                    stsc(samplesPerChunk = 2) +
                                    stsz(*samples.map { it.size }.toIntArray()) +
                                    stco(chunkOffset),
                            ),
                        ),
                ),
        )

    private fun tkhd(trackId: Int): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.writeInt(0)
        payload.writeInt(0)
        payload.writeInt(0)
        payload.writeInt(trackId)
        payload.writeInt(0)
        payload.writeInt(0)
        return atom("tkhd", payload.toByteArray())
    }

    private fun mdhd(timescale: Int): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.writeInt(0)
        payload.writeInt(0)
        payload.writeInt(0)
        payload.writeInt(timescale)
        return atom("mdhd", payload.toByteArray())
    }

    private fun hdlr(handler: String): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.writeInt(0)
        payload.writeInt(0)
        payload.write(handler.toByteArray(Charsets.US_ASCII))
        return atom("hdlr", payload.toByteArray())
    }

    private fun stts(
        sampleCount: Int,
        sampleDelta: Int,
        sampleCount2: Int,
        sampleDelta2: Int,
    ): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.writeInt(0)
        payload.writeInt(2)
        payload.writeInt(sampleCount)
        payload.writeInt(sampleDelta)
        payload.writeInt(sampleCount2)
        payload.writeInt(sampleDelta2)
        return atom("stts", payload.toByteArray())
    }

    private fun stsc(samplesPerChunk: Int): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.writeInt(0)
        payload.writeInt(1)
        payload.writeInt(1)
        payload.writeInt(samplesPerChunk)
        payload.writeInt(1)
        return atom("stsc", payload.toByteArray())
    }

    private fun stsz(vararg sampleSizes: Int): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.writeInt(0)
        payload.writeInt(0)
        payload.writeInt(sampleSizes.size)
        sampleSizes.forEach { payload.writeInt(it) }
        return atom("stsz", payload.toByteArray())
    }

    private fun stco(chunkOffset: Int): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.writeInt(0)
        payload.writeInt(1)
        payload.writeInt(chunkOffset)
        return atom("stco", payload.toByteArray())
    }

    private fun timedText(title: String): ByteArray {
        val titleBytes = title.toByteArray(Charsets.UTF_8)
        val bytes = ByteArrayOutputStream()
        bytes.writeShort(titleBytes.size)
        bytes.write(titleBytes)
        return bytes.toByteArray()
    }

    private fun intBytes(value: Int): ByteArray {
        val bytes = ByteArrayOutputStream()
        bytes.writeInt(value)
        return bytes.toByteArray()
    }

    private fun atom(type: String, payload: ByteArray): ByteArray {
        val bytes = ByteArrayOutputStream()
        bytes.writeInt(payload.size + 8)
        bytes.write(type.toByteArray(Charsets.US_ASCII))
        bytes.write(payload)
        return bytes.toByteArray()
    }

    private fun ByteArrayOutputStream.writeInt(value: Int) {
        write(byteArrayOf(
            (value shr 24).toByte(),
            (value shr 16).toByte(),
            (value shr 8).toByte(),
            value.toByte(),
        ))
    }

    private fun ByteArrayOutputStream.writeShort(value: Int) {
        write(byteArrayOf(
            (value shr 8).toByte(),
            value.toByte(),
        ))
    }

    private fun ByteArrayOutputStream.writeLong(value: Long) {
        write(byteArrayOf(
            (value shr 56).toByte(),
            (value shr 48).toByte(),
            (value shr 40).toByte(),
            (value shr 32).toByte(),
            (value shr 24).toByte(),
            (value shr 16).toByte(),
            (value shr 8).toByte(),
            value.toByte(),
        ))
    }
}
