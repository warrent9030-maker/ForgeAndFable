package com.forgeandfable.domain.player

/**
 * Layout model for the player's chapter-segmented scrubber.
 *
 * Each segment is a real chapter, sized by its duration, so the bar reads as
 * the shape of the book rather than decoration. Kept out of the Compose layer
 * so the windowing and weighting rules are unit-testable.
 */
data class ScrubberSegment(
    /** Index into the sorted chapter list, or [NO_CHAPTER] for the fallback bar. */
    val chapterIndex: Int,
    /** Relative width. Weights are clamped so short chapters stay tappable. */
    val weight: Float,
    /** Played portion of this segment, 0f..1f. */
    val fillFraction: Float,
    val isCurrent: Boolean,
    val label: String,
    val startMs: Long,
    val endMs: Long,
) {
    companion object {
        const val NO_CHAPTER = -1
    }
}

data class ScrubberModel(
    val segments: List<ScrubberSegment>,
    /** False when the book has no usable chapter data and the bar is a single span. */
    val hasChapters: Boolean,
    val totalChapters: Int,
    /** True when chapters exist either side of the visible window. */
    val hasEarlierChapters: Boolean,
    val hasLaterChapters: Boolean,
)

object ChapterScrubber {
    /**
     * Beyond this many blocks the segments stop being distinguishable — let
     * alone tappable — at phone width, so the bar windows around the current
     * chapter instead of shrinking to slivers.
     */
    const val MAX_SEGMENTS = 9

    private const val MIN_WEIGHT = 0.55f
    private const val MAX_WEIGHT = 2.0f

    fun model(state: PlaybackState): ScrubberModel =
        model(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            chapters = state.chapters,
            currentChapterIndex = state.currentChapterIndex,
            maxSegments = MAX_SEGMENTS,
        )

    fun model(
        positionMs: Long,
        durationMs: Long,
        chapters: List<PlayerChapter>,
        currentChapterIndex: Int,
        maxSegments: Int = MAX_SEGMENTS,
    ): ScrubberModel {
        val safePositionMs = positionMs.coerceAtLeast(0L)
        val safeDurationMs = durationMs.coerceAtLeast(0L)
        val bounds = chapterBounds(chapters, safeDurationMs)

        if (bounds.isEmpty()) {
            return fallbackModel(safePositionMs, safeDurationMs)
        }

        val current = resolveCurrentIndex(currentChapterIndex, bounds, safePositionMs)
        val window = window(bounds.size, current, maxSegments.coerceAtLeast(1))
        val visible = window.map { index -> bounds[index] }
        val averageDurationMs = visible
            .map { it.durationMs }
            .filter { it > 0L }
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?: 0.0

        val segments = window.map { index ->
            val bound = bounds[index]
            val weight = if (averageDurationMs > 0.0 && bound.durationMs > 0L) {
                (bound.durationMs / averageDurationMs).toFloat().coerceIn(MIN_WEIGHT, MAX_WEIGHT)
            } else {
                1f
            }
            ScrubberSegment(
                chapterIndex = index,
                weight = weight,
                fillFraction = fillFraction(bound, safePositionMs),
                isCurrent = index == current,
                label = PlaybackUx.displayChapterTitle(bound.chapter, index),
                startMs = bound.startMs,
                endMs = bound.endMs,
            )
        }

        return ScrubberModel(
            segments = segments,
            hasChapters = true,
            totalChapters = bounds.size,
            hasEarlierChapters = window.first() > 0,
            hasLaterChapters = window.last() < bounds.lastIndex,
        )
    }

    private fun fallbackModel(positionMs: Long, durationMs: Long): ScrubberModel {
        val fill = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        } else {
            0f
        }
        return ScrubberModel(
            segments = listOf(
                ScrubberSegment(
                    chapterIndex = ScrubberSegment.NO_CHAPTER,
                    weight = 1f,
                    fillFraction = fill,
                    isCurrent = true,
                    label = "Book progress",
                    startMs = 0L,
                    endMs = durationMs,
                ),
            ),
            hasChapters = false,
            totalChapters = 0,
            hasEarlierChapters = false,
            hasLaterChapters = false,
        )
    }

    private fun fillFraction(bound: ChapterBound, positionMs: Long): Float = when {
        positionMs >= bound.endMs -> 1f
        positionMs <= bound.startMs -> 0f
        bound.durationMs <= 0L -> 0f
        else -> ((positionMs - bound.startMs).toFloat() / bound.durationMs).coerceIn(0f, 1f)
    }

    /**
     * The player reports -1 before the first position update and while a book is
     * still loading, so fall back to locating the playhead in the chapter list.
     */
    private fun resolveCurrentIndex(
        currentChapterIndex: Int,
        bounds: List<ChapterBound>,
        positionMs: Long,
    ): Int {
        if (currentChapterIndex in bounds.indices) return currentChapterIndex
        val located = bounds.indexOfLast { positionMs >= it.startMs }
        return located.coerceIn(0, bounds.lastIndex)
    }

    private fun window(total: Int, current: Int, maxSegments: Int): List<Int> {
        if (total <= maxSegments) return (0 until total).toList()
        val half = (maxSegments - 1) / 2
        val start = (current - half).coerceIn(0, total - maxSegments)
        return (start until start + maxSegments).toList()
    }

    private fun chapterBounds(chapters: List<PlayerChapter>, durationMs: Long): List<ChapterBound> {
        if (chapters.isEmpty()) return emptyList()
        val sorted = chapters.sortedBy { it.startMs }
        val bounds = sorted.mapIndexed { index, chapter ->
            val startMs = chapter.startMs.coerceAtLeast(0L)
            val nextStartMs = sorted.getOrNull(index + 1)?.startMs?.takeIf { it > startMs }
            val endMs = chapter.endMs?.takeIf { it > startMs }
                ?: nextStartMs
                ?: durationMs.takeIf { it > startMs }
                ?: startMs
            ChapterBound(chapter = chapter, startMs = startMs, endMs = endMs)
        }
        // A single chapter with no measurable span carries no more information
        // than the plain bar, so treat it as no chapter data at all.
        return if (bounds.all { it.durationMs <= 0L }) emptyList() else bounds
    }

    private data class ChapterBound(
        val chapter: PlayerChapter,
        val startMs: Long,
        val endMs: Long,
    ) {
        val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    }
}
