package com.forgeandfable.data.metadata

import android.media.MediaMetadataRetriever
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.player.Mp4ChapterParser
import com.forgeandfable.domain.player.PlayerChapter
import java.io.File

/**
 * Tag-level metadata extracted from a local audio file via
 * [MediaMetadataRetriever], plus any embedded chapter list.
 *
 * Every field degrades gracefully: a malformed or unreadable file yields an
 * instance with zeros/blank strings rather than throwing, so import never
 * aborts on a single bad file.
 */
data class AudioFileMetadata(
    val durationMs: Long = 0L,
    val title: String? = null,
    val author: String? = null,
    val art: ByteArray? = null,
    val format: MediaFormat = MediaFormat.UNKNOWN,
    val chapters: List<EmbeddedChapter> = emptyList(),
)

/**
 * Reads [AudioFileMetadata] for [file]. Never throws: failures return a
 * best-effort [AudioFileMetadata] with whatever could be resolved.
 *
 * Embedded chapters come from the format-appropriate source:
 *  - MP4/M4B/M4A atoms via [Mp4ChapterParser] (Nero `chpl`, QuickTime text tracks).
 *  - MP3 ID3 `CHAP`/`CTOC` frames via [Id3ChapterParser].
 */
object AudioMetadataReader {

    fun read(file: File, format: MediaFormat): AudioFileMetadata {
        if (!file.exists() || !file.isFile) return AudioFileMetadata(format = format)

        val durationMs = readDurationMs(file)
        val tags = readTags(file)
        val chapters = readChapters(file, format)

        return AudioFileMetadata(
            durationMs = durationMs,
            title = tags.title,
            author = tags.author,
            art = tags.art,
            format = format,
            chapters = chapters,
        )
    }

    private fun readDurationMs(file: File): Long = withRetriever(file) { mmr ->
        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?: 0L
    } ?: 0L

    private data class Tags(val title: String?, val author: String?, val art: ByteArray?)

    private fun readTags(file: File): Tags = withRetriever(file) { mmr ->
        Tags(
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.ifBlank { null },
            author = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()?.ifBlank { null }
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim()?.ifBlank { null }
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)?.trim()?.ifBlank { null }
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.trim()?.ifBlank { null }),
            art = runCatching { mmr.embeddedPicture }.getOrNull(),
        )
    } ?: Tags(null, null, null)

    private fun readChapters(file: File, format: MediaFormat): List<EmbeddedChapter> =
        when (format) {
            MediaFormat.M4B, MediaFormat.M4A ->
                Mp4ChapterParser.parse(file).mapIndexed { index, chapter ->
                    chapter.toEmbedded(index)
                }
            MediaFormat.MP3 -> Id3ChapterParser.parse(file)
            else -> emptyList()
        }

    private fun PlayerChapter.toEmbedded(partIndex: Int) = EmbeddedChapter(
        title = title,
        startMs = startMs,
        endMs = endMs,
        sourcePartIndex = partIndex,
        sourceOffsetMs = startMs,
    )

    /**
     * Opens a [MediaMetadataRetriever] on [file], runs [block], and always
     * releases. Returns null on any failure so callers can fall back safely.
     */
    private inline fun <T> withRetriever(file: File, block: (MediaMetadataRetriever) -> T): T? {
        val mmr = MediaMetadataRetriever()
        try {
            runCatching { mmr.setDataSource(file.absolutePath) }.getOrElse { return null }
            return block(mmr)
        } finally {
            runCatching { mmr.release() }
        }
    }
}
