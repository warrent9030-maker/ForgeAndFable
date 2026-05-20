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
