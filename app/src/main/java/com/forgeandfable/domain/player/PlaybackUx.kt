package com.forgeandfable.domain.player

import java.util.Locale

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
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 3.0f
    const val SPEED_STEP = 0.1f
    val audiobookSpeeds = ((MIN_SPEED * 10).toInt()..(MAX_SPEED * 10).toInt()).map { it / 10f }
    val sleepTimerMinutes = listOf(15, 30, 45, 60)

    fun nextSpeed(currentSpeed: Float): Float {
        val currentIndex = audiobookSpeeds.indexOfFirst { it.nearlyEquals(currentSpeed) }
        return if (currentIndex == -1 || currentIndex == audiobookSpeeds.lastIndex) {
            audiobookSpeeds.first()
        } else {
            audiobookSpeeds[currentIndex + 1]
        }
    }

    fun closestSpeed(speed: Float): Float =
        audiobookSpeeds.minBy { kotlin.math.abs(it - speed) }

    fun remainingTimerMs(endsAtMs: Long?, nowMs: Long): Long? =
        endsAtMs?.minus(nowMs)?.coerceAtLeast(0L)

    fun sleepTimerStatus(state: PlaybackState): String {
        val status = when {
            state.sleepTimerIsFading -> "Fading out\u2026"
            state.sleepTimerIsEndOfChapter -> "Stops after chapter"
            else -> sleepTimerStatus(state.sleepTimerRemainingMs)
        }
        return if (state.sleepTimerIsAutomatic) "automatic, $status" else status
    }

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

    fun displayCurrentChapterLabel(state: PlaybackState): String =
        displayCurrentChapterLabel(
            currentChapter = state.currentChapter,
            chapters = state.chapters,
            currentChapterIndex = state.currentChapterIndex,
        )

    fun displayCurrentChapterLabel(
        currentChapter: String,
        chapters: List<PlayerChapter>,
        currentChapterIndex: Int,
    ): String {
        val sortedChapters = chapters.sortedBy { it.startMs }
        val trimmedCurrentChapter = currentChapter.trim()
        val chapter = sortedChapters.getOrNull(currentChapterIndex)
            ?: trimmedCurrentChapter
                .takeIf { it.isNotBlank() }
                ?.let { PlayerChapter(it, 0L) }
        if (chapter == null) return ""

        val fallbackIndex = when {
            currentChapterIndex >= 0 -> currentChapterIndex
            chapter.startMs > 0L -> sortedChapters.indexOfFirst { it.startMs == chapter.startMs }
            trimmedCurrentChapter.isNotBlank() -> genericChapterNumber(trimmedCurrentChapter)?.minus(1) ?: -1
            else -> -1
        }.coerceAtLeast(0)
        return displayChapterTitle(chapter, fallbackIndex)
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

    fun scrubPositionMs(progress: PlaybackProgressMetrics, fraction: Float): Long {
        val chapterStartMs = progress.currentChapterStartMs.coerceAtLeast(0L)
        val chapterEndMs = progress.currentChapterEndMs.coerceAtLeast(chapterStartMs)
        val chapterDurationMs = (chapterEndMs - chapterStartMs).coerceAtLeast(0L)
        if (chapterDurationMs == 0L) return chapterStartMs

        val offsetMs = (chapterDurationMs.toDouble() * fraction.coerceIn(0f, 1f)).toLong()
        return (chapterStartMs + offsetMs).coerceIn(chapterStartMs, chapterEndMs)
    }

    fun bookRemainingLabel(remainingMs: Long): String =
        "${formatTime(remainingMs)} left in book"

    /** The mini player's short form: its one line has no room for "in book". */
    fun compactRemainingLabel(remainingMs: Long): String =
        "${formatTime(remainingMs)} left"

    /** Any speed but normal, which the player marks as a setting that's on. */
    fun isCustomSpeed(speed: Float): Boolean = !speed.nearlyEquals(1f)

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
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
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

    private fun genericChapterNumber(title: String): Int? {
        val normalized = title.trim()
        if (
            !CHAPTER_ONLY_REGEX.matches(normalized) &&
            !NUMBER_ONLY_REGEX.matches(normalized) &&
            !TRACK_OR_PART_REGEX.matches(normalized)
        ) {
            return null
        }
        return DIGIT_REGEX.find(normalized)?.value?.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun Float.nearlyEquals(other: Float): Boolean =
        kotlin.math.abs(this - other) < 0.001f

    private val CHAPTER_ONLY_REGEX = Regex("""(?i)chapter\s*\d+""")
    private val NUMBER_ONLY_REGEX = Regex("""#?\d+""")
    private val TRACK_OR_PART_REGEX = Regex("""(?i)(track|part)\s*\d+""")
    private val DIGIT_REGEX = Regex("""\d+""")
}
