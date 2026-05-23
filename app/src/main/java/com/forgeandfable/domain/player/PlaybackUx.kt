package com.forgeandfable.domain.player

data class PlaybackProgressMetrics(
    val currentChapterStartMs: Long,
    val currentChapterEndMs: Long,
    val chapterPositionMs: Long,
    val chapterDurationMs: Long,
    val chapterProgressFraction: Float,
    val bookRemainingMs: Long,
    val isChapterRelative: Boolean,
)

object PlaybackUx {
    val audiobookSpeeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    val sleepTimerMinutes = listOf(15, 30, 45, 60)

    fun nextSpeed(currentSpeed: Float): Float {
        val currentIndex = audiobookSpeeds.indexOfFirst { it.nearlyEquals(currentSpeed) }
        return if (currentIndex == -1) {
            audiobookSpeeds.first()
        } else {
            audiobookSpeeds[(currentIndex + 1) % audiobookSpeeds.size]
        }
    }

    fun closestSpeed(speed: Float): Float =
        audiobookSpeeds.minBy { kotlin.math.abs(it - speed) }

    fun remainingTimerMs(endsAtMs: Long?, nowMs: Long): Long? =
        endsAtMs?.minus(nowMs)?.coerceAtLeast(0L)

    fun sleepTimerStatus(remainingMs: Long?): String =
        when {
            remainingMs == null -> "Off"
            remainingMs <= 0L -> "Stopping"
            else -> "Stops in ${formatRemainingMinutes(remainingMs)}"
        }

    fun displayChapterTitle(chapter: PlayerChapter?, index: Int): String {
        val title = chapter?.title.orEmpty().trim()
        return when {
            title.isBlank() -> fallbackChapterTitle(index)
            CHAPTER_ONLY_REGEX.matches(title) -> fallbackChapterTitle(index)
            NUMBER_ONLY_REGEX.matches(title) -> fallbackChapterTitle(index)
            TRACK_OR_PART_REGEX.matches(title) -> fallbackChapterTitle(index)
            else -> title
        }
    }

    fun chapterSubtitle(chapter: PlayerChapter, nextChapter: PlayerChapter?, durationMs: Long): String {
        val endMs = chapter.endMs
            ?: nextChapter?.startMs
            ?: durationMs.takeIf { it > chapter.startMs }
        return if (endMs != null && endMs > chapter.startMs) {
            "${formatTime(chapter.startMs)} - ${formatTime(endMs)}"
        } else {
            formatTime(chapter.startMs)
        }
    }

    fun progressMetrics(state: PlaybackState): PlaybackProgressMetrics =
        progressMetrics(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            chapters = state.chapters,
            currentChapterIndex = state.currentChapterIndex,
        )

    fun progressMetrics(
        positionMs: Long,
        durationMs: Long,
        chapters: List<PlayerChapter>,
        currentChapterIndex: Int,
    ): PlaybackProgressMetrics {
        val safePositionMs = positionMs.coerceAtLeast(0L)
        val safeDurationMs = durationMs.coerceAtLeast(0L)
        val bookRemainingMs = if (safeDurationMs > 0L) {
            (safeDurationMs - safePositionMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val sortedChapters = chapters.sortedBy { it.startMs }
        val chapter = sortedChapters.getOrNull(currentChapterIndex)
        val chapterStartMs = chapter?.startMs?.coerceAtLeast(0L)
        val nextChapterStartMs = sortedChapters
            .getOrNull(currentChapterIndex + 1)
            ?.startMs
            ?.takeIf { startMs -> chapterStartMs != null && startMs > chapterStartMs }
        val chapterEndMs = chapter?.endMs
            ?.takeIf { endMs -> chapterStartMs != null && endMs > chapterStartMs }
            ?: nextChapterStartMs
            ?: safeDurationMs.takeIf { duration -> chapterStartMs != null && duration > chapterStartMs }

        if (chapterStartMs != null && chapterEndMs != null && chapterEndMs > chapterStartMs) {
            val chapterDurationMs = chapterEndMs - chapterStartMs
            val chapterPositionMs = (safePositionMs - chapterStartMs).coerceIn(0L, chapterDurationMs)
            return PlaybackProgressMetrics(
                currentChapterStartMs = chapterStartMs,
                currentChapterEndMs = chapterEndMs,
                chapterPositionMs = chapterPositionMs,
                chapterDurationMs = chapterDurationMs,
                chapterProgressFraction = chapterPositionMs.toFloat() / chapterDurationMs,
                bookRemainingMs = bookRemainingMs,
                isChapterRelative = true,
            )
        }

        val wholeBookPositionMs = if (safeDurationMs > 0L) {
            safePositionMs.coerceIn(0L, safeDurationMs)
        } else {
            safePositionMs
        }
        val wholeBookProgress = if (safeDurationMs > 0L) {
            wholeBookPositionMs.toFloat() / safeDurationMs
        } else {
            0f
        }
        return PlaybackProgressMetrics(
            currentChapterStartMs = 0L,
            currentChapterEndMs = safeDurationMs,
            chapterPositionMs = wholeBookPositionMs,
            chapterDurationMs = safeDurationMs,
            chapterProgressFraction = wholeBookProgress,
            bookRemainingMs = bookRemainingMs,
            isChapterRelative = false,
        )
    }

    fun bookRemainingLabel(remainingMs: Long): String =
        "${formatTime(remainingMs)} left in book"

    fun formatSpeed(speed: Float): String =
        if (speed.nearlyEquals(speed.toInt().toFloat())) {
            "${speed.toInt()}x"
        } else {
            "${speed}x"
        }

    fun formatTime(ms: Long): String {
        val totalSeconds = (ms / 1000).coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    private fun formatRemainingMinutes(ms: Long): String {
        val totalMinutes = ((ms + 59_999L) / 60_000L).coerceAtLeast(1L)
        return if (totalMinutes >= 60L) {
            val hours = totalMinutes / 60L
            val minutes = totalMinutes % 60L
            if (minutes == 0L) "${hours}h" else "${hours}h ${minutes}m"
        } else {
            "${totalMinutes}m"
        }
    }

    private fun fallbackChapterTitle(index: Int): String =
        "Chapter ${index.coerceAtLeast(0) + 1}"

    private fun Float.nearlyEquals(other: Float): Boolean =
        kotlin.math.abs(this - other) < 0.001f

    private val CHAPTER_ONLY_REGEX = Regex("""(?i)chapter\s*\d+""")
    private val NUMBER_ONLY_REGEX = Regex("""#?\d+""")
    private val TRACK_OR_PART_REGEX = Regex("""(?i)(track|part)\s*\d+""")
}
