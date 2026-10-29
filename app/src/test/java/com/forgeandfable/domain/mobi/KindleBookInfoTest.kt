package com.forgeandfable.domain.mobi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

/** Lens ux-2026-10-27-1: imported AZW3 books were named after the file. */
class KindleBookInfoTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun calibreAzw3AndJointMobiGiveTitleAndAuthor() {
        listOf("kf8-sample.azw3", "kf8-joint.mobi").forEach { name ->
            val info = KindleBookInfo.read(fixture(name))

            assertEquals(name, "Forge Fixture", info?.title)
            assertEquals(name, "Test Author", info?.author)
            assertNull(name, info?.cover)
        }
    }

    @Test
    fun exthCoverRecordAndEveryAuthorAreRead() {
        val file = mobi(
            exth = listOf(
                503 to "Alice's Adventures in Wonderland".toByteArray(),
                100 to "Lewis Carroll".toByteArray(),
                100 to "John Tenniel".toByteArray(),
                201 to u32(1),
            ),
            resources = listOf(PNG_HEADER, JPEG),
        )

        val info = KindleBookInfo.read(file)

        assertEquals("Alice's Adventures in Wonderland", info?.title)
        assertEquals("Lewis Carroll, John Tenniel", info?.author)
        assertArrayEquals(JPEG, info?.cover)
    }

    @Test
    fun withoutExthTheHeaderNameIsTheTitleInItsOwnEncoding() {
        val file = mobi(exth = null, fullName = "Café Stories".toByteArray(Charsets.ISO_8859_1), encoding = 1252)

        val info = KindleBookInfo.read(file)

        assertEquals("Café Stories", info?.title)
        assertNull(info?.author)
    }

    @Test
    fun aCoverOffsetOfNoneOutOfRangeOrNotAnImageIsIgnored() {
        listOf(u32(-1), u32(5), u32(0)).forEach { offset ->
            val file = mobi(exth = listOf(201 to offset), resources = listOf(byteArrayOf(1, 2, 3, 4)))
            assertNull(KindleBookInfo.read(file)?.cover)
        }
    }

    @Test
    fun anythingElseGivesNullSoTheFilenameIsUsed() {
        assertNull(KindleBookInfo.read(temp.newFile("empty.azw3")))
        assertNull(KindleBookInfo.read(temp.newFile("text.mobi").apply { writeText("not a kindle book") }))
    }

    private fun fixture(name: String): File {
        val bytes = requireNotNull(javaClass.getResourceAsStream("/mobi/$name")) { "missing fixture $name" }
            .use { it.readBytes() }
        return temp.newFile(name).apply { writeBytes(bytes) }
    }

    /** A minimal BOOKMOBI: record 0, one text record, then [resources] (the first resource is record 2). */
    private fun mobi(
        exth: List<Pair<Int, ByteArray>>?,
        fullName: ByteArray = "Header Name".toByteArray(),
        encoding: Int = 65001,
        resources: List<ByteArray> = emptyList(),
    ): File {
        val exthBytes = exth?.let { entries ->
            val body = ByteArrayOutputStream()
            entries.forEach { (type, data) -> body.write(u32(type)); body.write(u32(8 + data.size)); body.write(data) }
            ByteArrayOutputStream().apply {
                write("EXTH".toByteArray()); write(u32(12 + body.size())); write(u32(entries.size)); write(body.toByteArray())
            }.toByteArray()
        } ?: ByteArray(0)
        val headerEnd = 16 + MOBI_HEADER_LENGTH
        val record0 = ByteBuffer.allocate(headerEnd + exthBytes.size + fullName.size).apply {
            putShort(0, 1)
            put(16, "MOBI".toByteArray())
            putInt(20, MOBI_HEADER_LENGTH)
            putInt(28, encoding)
            putInt(0x54, headerEnd + exthBytes.size)
            putInt(0x58, fullName.size)
            putInt(0x6C, 2)
            putInt(0x80, if (exth != null) 0x40 else 0)
            put(headerEnd, exthBytes)
            put(headerEnd + exthBytes.size, fullName)
        }.array()
        val records = listOf(record0, "text".toByteArray()) + resources
        val tableEnd = 78 + records.size * 8 + 2
        val header = ByteBuffer.allocate(tableEnd).apply {
            put(60, "BOOKMOBI".toByteArray())
            putShort(76, records.size.toShort())
            var offset = tableEnd
            records.forEachIndexed { index, record ->
                putInt(78 + index * 8, offset)
                offset += record.size
            }
        }.array()
        return temp.newFile("book-${System.nanoTime()}.mobi").apply {
            writeBytes(header + records.reduce { acc, bytes -> acc + bytes })
        }
    }

    private fun u32(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()

    private companion object {
        const val MOBI_HEADER_LENGTH = 232
        val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 9, 9)
        val PNG_HEADER = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)
    }
}
