package com.forgeandfable.domain.edition

import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.MediaType
import kotlin.math.ceil
import kotlin.math.roundToLong

/**
 * Translates a reading position between linked editions of the same work.
 *
 * The app never has a real text-to-audio alignment, so the only quantity that
 * means the same thing on both sides is the normalised 0…1 fraction that both
 * the reader and the player already keep. Everything here is a projection of
 * that fraction onto whatever concrete coordinate the target edition uses —
 * milliseconds for an audiobook, a page for a paged ebook.
 *
 * The projection is deliberately best-effort: a target whose duration or page
 * count is still unknown gets a fraction and nothing else, and the mirrored row
 * is stamped with [ProgressEntity.mirroredFromItemId] so that a consumer which
 * later learns the true layout can recompute the position itself.
 */
object EditionProgressMapper {

    /**
     * A mirrored row is backdated by this much so that "continue where you left
     * off" still prefers the edition the user was actually using, even though
     * both rows were written in the same instant.
     */
    private const val MIRROR_BACKDATE_MS = 1L

    /**
     * Builds the row to store against [target] given freshly saved [source] progress.
     *
     * [existing] is the target's current row, preserved for its primary key so
     * the upsert updates in place rather than orphaning the old row.
     */
    fun mirroredProgress(
        source: ProgressEntity,
        target: LibraryItemEntity,
        existing: ProgressEntity?,
        targetChapters: List<ChapterEntity> = emptyList(),
    ): ProgressEntity {
        val fraction = source.progress.coerceIn(0.0, 1.0)
        val positionMs = audioPositionMs(fraction, target)
        val chapter = chapterAt(positionMs, targetChapters)
        return (existing ?: ProgressEntity(libraryItemId = target.id)).copy(
            libraryItemId = target.id,
            progress = fraction,
            positionMs = positionMs,
            currentPage = pageFor(fraction, target),
            chapterIndex = chapter?.chapterIndex ?: 0,
            currentChapter = chapter?.title,
            lastUpdatedAt = source.lastUpdatedAt - MIRROR_BACKDATE_MS,
            isCompleted = source.isCompleted,
            mirroredFromItemId = source.libraryItemId,
        )
    }

    /** Milliseconds into [target], or 0 when it is not an audiobook of known length. */
    fun audioPositionMs(fraction: Double, target: LibraryItemEntity): Long =
        if (target.mediaType == MediaType.AUDIOBOOK && target.durationMs > 0L) {
            (fraction.coerceIn(0.0, 1.0) * target.durationMs).roundToLong()
                .coerceIn(0L, target.durationMs)
        } else {
            0L
        }

    /**
     * 1-based page in [target], or 0 when its page count is unknown.
     *
     * Inverts `PdfPaging.normalizedProgress`, which reports `page / totalPages`,
     * so a round trip through both lands back on the same page.
     */
    fun pageFor(fraction: Double, target: LibraryItemEntity): Int {
        val pages = target.pageCount
        if (pages <= 0) return 0
        return ceil(fraction.coerceIn(0.0, 1.0) * pages).toInt().coerceIn(1, pages)
    }

    /** The last chapter starting at or before [positionMs]. */
    fun chapterAt(positionMs: Long, chapters: List<ChapterEntity>): ChapterEntity? =
        chapters.filter { it.startMs <= positionMs }.maxByOrNull { it.startMs }
            ?: chapters.minByOrNull { it.startMs }

    /**
     * Loose identity for "these are the same work", used only to *suggest* a
     * link — the actual link is always the user's explicit choice, because
     * abridgements, translations and box sets all collide under any cheap
     * normalisation.
     */
    fun workKey(title: String, author: String): String =
        "${normalize(title)}|${normalize(author)}"

    private fun normalize(value: String): String =
        value.lowercase()
            .replace(SUBTITLE, "")
            .replace(NOISE, " ")
            .split(' ')
            .filter { it.isNotBlank() && it !in STOP_WORDS }
            .joinToString(" ")

    /** Everything after a `:` or ` - ` is an edition/subtitle flourish more often than not. */
    private val SUBTITLE = Regex("""\s*[:—]\s.*$|\s+-\s.*$""")
    private val NOISE = Regex("""[^a-z0-9]+""")
    private val STOP_WORDS = setOf(
        "a", "an", "the",
        "unabridged", "abridged", "audiobook", "ebook", "novel", "book",
    )
}
