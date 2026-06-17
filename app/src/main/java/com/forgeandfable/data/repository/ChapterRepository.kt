package com.forgeandfable.data.repository

import com.forgeandfable.data.local.dao.ChapterDao
import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.metadata.AudioFileMetadata
import com.forgeandfable.data.metadata.EmbeddedChapter
import com.forgeandfable.domain.player.PlayerChapter
import kotlinx.coroutines.flow.Flow

/**
 * Owns the persisted chapter list for a library item, and the logic that turns
 * per-file embedded chapters into a single book-wide timeline.
 */
class ChapterRepository(
    private val chapterDao: ChapterDao,
) {

    fun observe(itemId: Long): Flow<List<ChapterEntity>> =
        chapterDao.observeForItem(itemId)

    suspend fun get(itemId: Long): List<ChapterEntity> =
        chapterDao.getForItem(itemId)

    suspend fun count(itemId: Long): Int = chapterDao.countForItem(itemId)

    suspend fun save(itemId: Long, chapters: List<ChapterEntity>) {
        chapterDao.replaceForItem(itemId, chapters)
    }

    suspend fun delete(itemId: Long) {
        chapterDao.deleteForItem(itemId)
    }

    /**
     * Load persisted chapters for [itemId] as runtime [PlayerChapter]s on the
     * book-wide timeline, sorted by start time. Empty if none are stored.
     */
    suspend fun playerChapters(itemId: Long): List<PlayerChapter> =
        get(itemId).map { it.toPlayerChapter() }.sortedBy { it.startMs }

    /**
     * Build a book-wide chapter list from per-file metadata, offsetting each
     * part's embedded chapters by the cumulative duration of prior parts.
     *
     * Parts without embedded chapters are synthesized as a single whole-file
     * chapter (titled from the part's tag/filename, falling back to "Part N").
     *
     * @param perFile Ordered metadata for each part file (single-element list for
     *  single-file books).
     * @param partTitles Optional display titles per part (e.g. filename stem);
     *  indexed parallel to [perFile]. Used for synthesized chapters.
     */
    fun buildBookChapters(
        perFile: List<AudioFileMetadata>,
        partTitles: List<String?> = emptyList(),
    ): List<ChapterEntity> {
        if (perFile.isEmpty()) return emptyList()

        val cumulativeOffsets = ArrayList<Long>(perFile.size)
        var running = 0L
        for (meta in perFile) {
            cumulativeOffsets += running
            running += meta.durationMs.coerceAtLeast(0L)
        }

        val results = ArrayList<ChapterEntity>()
        perFile.forEachIndexed { partIndex, meta ->
            val partTitle = partTitles.getOrNull(partIndex)
            val partOffsetMs = cumulativeOffsets[partIndex]
            if (meta.chapters.isNotEmpty()) {
                meta.chapters.forEach { embedded ->
                    results += embedded.toEntity(partIndex, partOffsetMs)
                }
            } else {
                results += synthesizeWholeFileChapter(partIndex, partTitle, meta, partOffsetMs)
            }
        }
        // De-dup by (startMs, title) for safety, then sort by book-wide start.
        return results
            .distinctBy { it.startMs to it.title }
            .sortedBy { it.startMs }
    }

    private fun synthesizeWholeFileChapter(
        partIndex: Int,
        partTitle: String?,
        meta: AudioFileMetadata,
        partOffsetMs: Long,
    ): ChapterEntity {
        val title = partTitle?.takeIf { it.isNotBlank() }
            ?: "Part ${partIndex + 1}"
        return ChapterEntity(
            libraryItemId = 0L, // assigned by save()
            chapterIndex = 0, // assigned by replaceForItem()
            title = title,
            startMs = partOffsetMs, // book-wide start = cumulative offset of this part
            endMs = (partOffsetMs + meta.durationMs).takeIf { meta.durationMs > 0 },
            sourcePartIndex = partIndex,
            sourceOffsetMs = 0L, // starts at the beginning of its part
        )
    }

    private fun EmbeddedChapter.toEntity(partIndex: Int, partOffsetMs: Long): ChapterEntity {
        val resolvedPart = if (partIndex > 0) partIndex else sourcePartIndex
        return ChapterEntity(
            libraryItemId = 0L,
            chapterIndex = 0,
            title = title,
            startMs = sourceOffsetMs + partOffsetMs,
            endMs = endMs?.let { it + partOffsetMs },
            sourcePartIndex = resolvedPart,
            sourceOffsetMs = sourceOffsetMs,
        )
    }

    private fun ChapterEntity.toPlayerChapter() = PlayerChapter(
        title = title,
        startMs = startMs,
        endMs = endMs,
    )
}

/**
 * Maps a book-wide [ChapterEntity.startMs] back to the (part index, in-part
 * offset) pair needed for ExoPlayer seeking across a multi-item playlist.
 *
 * Returns `(0, bookMs)` when there are no part offsets — i.e. single-file.
 */
object BookTimeline {
    fun resolvePosition(bookMs: Long, partDurationsMs: List<Long>): Pair<Int, Long> {
        if (partDurationsMs.isEmpty()) return 0 to bookMs.coerceAtLeast(0L)
        var remaining = bookMs.coerceAtLeast(0L)
        partDurationsMs.forEachIndexed { index, duration ->
            if (index == partDurationsMs.lastIndex) return index to remaining
            if (remaining < duration) return index to remaining
            remaining -= duration.coerceAtLeast(0L)
        }
        return partDurationsMs.lastIndex to remaining
    }

    /** Total book duration from per-part durations. */
    fun totalDurationMs(partDurationsMs: List<Long>): Long =
        partDurationsMs.sumOf { it.coerceAtLeast(0L) }

    /**
     * Convert an ExoPlayer (windowIndex, positionInWindow) into a book-wide ms.
     */
    fun bookPositionMs(windowIndex: Int, positionInWindowMs: Long, partDurationsMs: List<Long>): Long {
        if (partDurationsMs.isEmpty()) return positionInWindowMs.coerceAtLeast(0L)
        val prefix = partDurationsMs.subList(0, windowIndex.coerceIn(0, partDurationsMs.size))
            .sumOf { it.coerceAtLeast(0L) }
        return prefix + positionInWindowMs.coerceAtLeast(0L)
    }
}
