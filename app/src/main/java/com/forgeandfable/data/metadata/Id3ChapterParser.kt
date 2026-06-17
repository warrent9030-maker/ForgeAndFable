package com.forgeandfable.data.metadata

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.ChapterTocFrame
import androidx.media3.extractor.metadata.id3.Id3Decoder
import androidx.media3.extractor.metadata.id3.Id3Frame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import java.io.File
import java.io.RandomAccessFile

/**
 * Reads ID3v2 `CHAP`/`CTOC` chapters from an MP3 (or any ID3-tagged) file by
 * delegating frame decoding to Media3's [Id3Decoder].
 *
 * Today [ForgePlayerManager][com.forgeandfable.domain.player.ForgePlayerManager]
 * only learns about these frames asynchronously during playback (when ExoPlayer's
 * extractor emits them via `onMetadata`), which is late and unreliable. Parsing
 * them up-front — at import — makes single-file MP3 chapter detection reliable
 * and lets us persist the chapter list.
 *
 * Never throws: any malformed input returns an empty list.
 */
@OptIn(UnstableApi::class)
object Id3ChapterParser {

    private const val ID3_MAGIC_0 = 'I'.code.toByte()
    private const val ID3_MAGIC_1 = 'D'.code.toByte()
    private const val ID3_MAGIC_2 = '3'.code.toByte()
    private const val HEADER_LENGTH = 10
    private const val FOOTER_FLAG = 0x10
    /** Bound the tag we are willing to buffer+decode. Generous enough for large embedded artwork. */
    private const val MAX_TAG_BYTES = 8L * 1024 * 1024

    fun parse(file: File): List<EmbeddedChapter> {
        if (!file.exists() || !file.isFile) return emptyList()
        return runCatching {
            val tagBytes = readId3Tag(file) ?: return emptyList()
            val metadata = Id3Decoder().decode(tagBytes, tagBytes.size) ?: return emptyList()
            chaptersFrom(metadata)
        }.getOrElse { emptyList() }
    }

    /**
     * Reads the complete ID3v2 tag (header + frames, plus optional footer) from
     * the head of [file]. Returns null if the file has no ID3v2 tag or the tag
     * is implausibly large.
     */
    private fun readId3Tag(file: File): ByteArray? {
        RandomAccessFile(file, "r").use { input ->
            val fileLength = input.length()
            if (fileLength < HEADER_LENGTH) return null
            val header = ByteArray(HEADER_LENGTH)
            input.readFully(header)

            if (header[0] != ID3_MAGIC_0 || header[1] != ID3_MAGIC_1 || header[2] != ID3_MAGIC_2) {
                return null
            }
            val flags = header[5].toInt() and 0xFF
            val bodySize = synchsafeToInt(header, 6)
            if (bodySize <= 0) return null
            val hasFooter = (flags and FOOTER_FLAG) != 0
            val totalSize = (HEADER_LENGTH + bodySize + if (hasFooter) HEADER_LENGTH else 0).toLong()
            if (totalSize > MAX_TAG_BYTES) return null
            val toRead = minOf(totalSize, fileLength).toInt()

            val tag = ByteArray(toRead)
            System.arraycopy(header, 0, tag, 0, HEADER_LENGTH)
            input.readFully(tag, HEADER_LENGTH, toRead - HEADER_LENGTH)
            return tag
        }
    }

    /** ID3v2 synchsafe integer: 4 bytes, 7 bits each, big-endian. */
    private fun synchsafeToInt(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)
    }

    private fun chaptersFrom(metadata: Metadata): List<EmbeddedChapter> {
        val chapterFrames = (0 until metadata.length()).mapNotNull { index ->
            metadata[index] as? ChapterFrame
        }
        if (chapterFrames.isEmpty()) return emptyList()

        val byChapterId = chapterFrames.associateBy { it.chapterId }
        val orderedIds = orderedChapterIds(metadata, byChapterId.keys)

        val ordered = if (orderedIds.isNotEmpty()) {
            orderedIds.mapNotNull { byChapterId[it] }
        } else {
            chapterFrames.sortedBy { it.startTimeMs.toLong() }
        }

        return ordered.mapIndexed { index, frame ->
            EmbeddedChapter(
                title = titleOf(frame, index),
                startMs = frame.startTimeMs.toLong().coerceAtLeast(0L),
                endMs = frame.endTimeMs.takeIf { it > 0 }?.toLong(),
                sourcePartIndex = 0,
                sourceOffsetMs = frame.startTimeMs.toLong().coerceAtLeast(0L),
            )
        }
    }

    /**
     * If an ordered CTOC frame exists, returns its child chapter IDs in order so
     * chapters render in the authoring order rather than by start time.
     */
    private fun orderedChapterIds(metadata: Metadata, known: Set<String>): List<String> {
        val ctocs = (0 until metadata.length()).mapNotNull { metadata[it] as? ChapterTocFrame }
        val ordered = ctocs.firstOrNull { it.isOrdered && it.children.isNotEmpty() }
            ?: ctocs.firstOrNull { it.children.isNotEmpty() }
            ?: return emptyList()
        return ordered.children.toList().filter { it in known }
    }

    private fun titleOf(frame: ChapterFrame, fallbackIndex: Int): String {
        repeat(frame.subFrameCount) { index ->
            val sub = frame.getSubFrame(index)
            if (sub is TextInformationFrame && sub.id == "TIT2") {
                val title = sub.values.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
                if (title != null) return title
            }
        }
        return idBasedTitle(frame, fallbackIndex)
    }

    private fun idBasedTitle(frame: Id3Frame, fallbackIndex: Int): String =
        frame.chapterIdOrNull()?.trim()?.takeIf { it.isNotBlank() }
            ?: "Chapter ${fallbackIndex + 1}"

    private fun Id3Frame.chapterIdOrNull(): String? = when (this) {
        is ChapterFrame -> chapterId
        else -> null
    }
}
