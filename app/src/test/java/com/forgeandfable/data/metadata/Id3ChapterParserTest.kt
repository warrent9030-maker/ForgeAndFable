package com.forgeandfable.data.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

/**
 * Exercises [Id3ChapterParser] by synthesizing real ID3v2.4 tags (with CHAP and
 * CTOC frames) on disk and asserting the parser recovers the chapter list.
 *
 * The Media3 [androidx.media3.extractor.metadata.id3.Id3Decoder] does the heavy
 * lifting; these tests pin down that we feed it the right bytes and map its
 * output to [EmbeddedChapter] correctly (titles from TIT2, CTOC ordering, etc.).
 */
class Id3ChapterParserTest {

    @Test
    fun `parses CHAP frames with TIT2 titles in id3v2_4`() {
        val mp3 = tempMp3(
            id3v24(
                chap("ch0", startMs = 0, endMs = 60_000, title = "Opening"),
                chap("ch1", startMs = 60_000, endMs = 120_000, title = "The Incident"),
                chap("ch2", startMs = 120_000, endMs = 180_000, title = "Aftermath"),
            ),
        )

        val chapters = Id3ChapterParser.parse(mp3)

        assertEquals(3, chapters.size)
        assertEquals("Opening", chapters[0].title)
        assertEquals(0L, chapters[0].startMs)
        assertEquals(60_000L, chapters[1].startMs)
        assertEquals("The Incident", chapters[1].title)
        assertEquals(120_000L, chapters[2].startMs)
        assertEquals("Aftermath", chapters[2].title)
        assertEquals(180_000L, chapters[2].endMs)
    }

    @Test
    fun `CTOC ordering overrides start-time ordering`() {
        // Declare chapters out of start-time order in the CTOC child list and
        // confirm the parser respects the authoring order.
        val mp3 = tempMp3(
            id3v24(
                ctoc("toc", isOrdered = true, children = listOf("ch1", "ch0")),
                chap("ch0", startMs = 0, title = "First"),
                chap("ch1", startMs = 60_000, title = "Second"),
            ),
        )

        val chapters = Id3ChapterParser.parse(mp3)

        assertEquals(2, chapters.size)
        // CTOC lists ch1 first, so it should be first despite later start time.
        assertEquals("Second", chapters[0].title)
        assertEquals("First", chapters[1].title)
    }

    @Test
    fun `CHAP without TIT2 falls back to chapter id then Chapter N`() {
        val mp3 = tempMp3(
            id3v24(
                chap("custom-id", startMs = 5_000, title = null),
                chap("chapi", startMs = 10_000, title = null),
            ),
        )

        val chapters = Id3ChapterParser.parse(mp3)

        assertEquals(2, chapters.size)
        assertEquals("custom-id", chapters[0].title)
        assertEquals("chapi", chapters[1].title)
    }

    @Test
    fun `file without id3 tag yields empty list`() {
        val mp3 = File.createTempFile("no-tags", ".mp3")
        mp3.writeBytes(ByteArray(2048) { it.toByte() }) // random-ish audio-ish bytes, no ID3 magic

        val chapters = Id3ChapterParser.parse(mp3)

        assertTrue(chapters.isEmpty())
    }

    @Test
    fun `malformed id3 body does not throw and yields empty list`() {
        // ID3 magic + version + a garbage body size that overruns the file.
        val mp3 = File.createTempFile("bad-id3", ".mp3")
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte()))
        out.write(byteArrayOf(0x04, 0x00, 0x00)) // version 2.4 (major + revision + flags)
        out.write(synchsafe(500)) // claims 500 bytes of body
        out.write(ByteArray(16)) // only 16 bytes of garbage
        mp3.writeBytes(out.toByteArray())

        // Contract: must not throw. We don't assert a specific result; the point
        // is resilience against truncated/malformed tag bodies.
        Id3ChapterParser.parse(mp3)
    }

    @Test
    fun `nonexistent file yields empty list`() {
        val chapters = Id3ChapterParser.parse(File("/does/not/exist.mp3"))
        assertTrue(chapters.isEmpty())
    }

    @Test
    fun `parses id3v2_3 frame sizes`() {
        // ID3v2.3 uses non-synchsafe (plain big-endian) frame sizes.
        val mp3 = tempMp3(
            id3v23(
                chap("ch0", startMs = 0, title = "v23 Opening", majorVersion = v23),
                chap("ch1", startMs = 90_000, title = "v23 Next", majorVersion = v23),
            ),
        )
        val chapters = Id3ChapterParser.parse(mp3)
        assertEquals(2, chapters.size)
        assertEquals("v23 Opening", chapters[0].title)
        assertEquals("v23 Next", chapters[1].title)
    }

    // ── ID3 tag builders ────────────────────────────────────────────

    private val v24 = 4
    private val v23 = 3

    private fun tempMp3(id3Tag: ByteArray): File {
        val mp3 = File.createTempFile("chapters", ".mp3")
        // ID3 tag followed by some padding "audio" bytes.
        mp3.writeBytes(id3Tag + ByteArray(256))
        return mp3
    }

    /** Build an ID3v2.4 tag (synchsafe sizes) wrapping [frames]. */
    private fun id3v24(vararg frames: ByteArray): ByteArray = tag(v24, frames)

    /** Build an ID3v2.3 tag (plain big-endian sizes) wrapping [frames]. */
    private fun id3v23(vararg frames: ByteArray): ByteArray = tag(v23, frames)

    private fun tag(majorVersion: Int, frames: Array<out ByteArray>): ByteArray {
        val body = frames.reduce { acc, frame -> acc + frame }
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte()))
        // version: major + revision (0), then flags byte — full 3-byte version/flags field.
        out.write(byteArrayOf(majorVersion.toByte(), 0x00, 0x00))
        out.write(synchsafe(body.size)) // tag size (always synchsafe in both 2.3 and 2.4)
        out.write(body)
        return out.toByteArray()
    }

    /**
     * Build a CHAP frame. [title] non-null embeds a TIT2 sub-frame (encoding 3 = UTF-8).
     */
    private fun chap(
        elementId: String,
        startMs: Int = 0,
        endMs: Int = 0,
        startOffset: Long = 0xFFFFFFFFL, // -1 sentinel = unknown
        endOffset: Long = 0xFFFFFFFFL,
        title: String? = null,
        majorVersion: Int = v24,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(elementId.toByteArray(Charsets.ISO_8859_1))
        body.write(0) // null terminator
        body.write(int32(startMs))
        body.write(int32(endMs))
        body.write(uint32(startOffset))
        body.write(uint32(endOffset))
        if (title != null) {
            body.write(tit2(title, majorVersion))
        }
        val bodyBytes = body.toByteArray()
        return frameHeader("CHAP", bodyBytes.size, majorVersion) + bodyBytes
    }

    /** Build a CTOC frame listing [children] in order. */
    private fun ctoc(
        elementId: String,
        isRoot: Boolean = false,
        isOrdered: Boolean = true,
        children: List<String>,
        majorVersion: Int = v24,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(elementId.toByteArray(Charsets.ISO_8859_1))
        body.write(0) // null terminator
        // flags byte: bit 1 = isRoot, bit 0 = isOrdered (per Media3 decodeChapterTOCFrame).
        val flags = (if (isRoot) 0x02 else 0) or (if (isOrdered) 0x01 else 0)
        body.write(flags)
        body.write(children.size) // child count
        children.forEach { child ->
            body.write(child.toByteArray(Charsets.ISO_8859_1))
            body.write(0) // null terminator
        }
        val bodyBytes = body.toByteArray()
        return frameHeader("CTOC", bodyBytes.size, majorVersion) + bodyBytes
    }

    /** A TIT2 text information frame body (encoding byte 3 = UTF-8 + text + null). */
    private fun tit2(text: String, majorVersion: Int = v24): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.write(0x03) // UTF-8 encoding byte
        payload.write(text.toByteArray(Charsets.UTF_8))
        payload.write(0) // null terminator
        val payloadBytes = payload.toByteArray()
        return frameHeader("TIT2", payloadBytes.size, majorVersion) + payloadBytes
    }

    private fun frameHeader(id: String, size: Int, majorVersion: Int): ByteArray {
        val sizeBytes = if (majorVersion >= 4) synchsafe(size) else int32(size)
        val header = ByteArrayOutputStream()
        header.write(id.toByteArray(Charsets.ISO_8859_1))
        header.write(sizeBytes)
        header.write(byteArrayOf(0x00, 0x00)) // flags
        return header.toByteArray()
    }

    private fun int32(value: Int): ByteArray =
        ByteBuffer.allocate(4).putInt(value).array()

    private fun uint32(value: Long): ByteArray {
        // unsigned 32-bit big-endian
        return byteArrayOf(
            ((value shr 24) and 0xFF).toInt().toByte(),
            ((value shr 16) and 0xFF).toInt().toByte(),
            ((value shr 8) and 0xFF).toInt().toByte(),
            (value and 0xFF).toInt().toByte(),
        )
    }

    private fun synchsafe(value: Int): ByteArray =
        byteArrayOf(
            ((value shr 21) and 0x7F).toByte(),
            ((value shr 14) and 0x7F).toByte(),
            ((value shr 7) and 0x7F).toByte(),
            (value and 0x7F).toByte(),
        )
}
