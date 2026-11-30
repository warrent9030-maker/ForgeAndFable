package com.forgeandfable.ui.widget

import com.forgeandfable.domain.player.PlaybackState
import com.forgeandfable.domain.player.showsPauseButton
import kotlin.math.roundToInt

/**
 * What the home-screen widget shows. Kept coarse on purpose (whole percent,
 * no position) so the widget redraws on play/pause, a book change or a percent
 * of progress, not every second.
 */
data class NowPlayingWidgetModel(
    val hasBook: Boolean,
    val title: String,
    val author: String,
    val coverUrl: String?,
    /** 0..100, or null when the length isn't known yet. */
    val progressPercent: Int?,
    /** Shows Pause; otherwise Play. */
    val isPlaying: Boolean,
) {
    val playPauseDescription: String
        get() = when {
            !hasBook -> "Play"
            isPlaying -> "Pause $title"
            else -> "Play $title"
        }

    val progressDescription: String?
        get() = progressPercent?.let { "$it% listened" }

    companion object {
        val EMPTY = NowPlayingWidgetModel(
            hasBook = false,
            title = "Nothing playing",
            author = "Open your library",
            coverUrl = null,
            progressPercent = null,
            isPlaying = false,
        )
    }
}

object NowPlayingWidgetMapper {
    /**
     * The player's state is the widget's only source: on a cold start the app
     * restores the last book, paused, before anything else reads it.
     */
    fun from(state: PlaybackState): NowPlayingWidgetModel {
        if (state.libraryItemId == null || state.currentTitle.isBlank()) return NowPlayingWidgetModel.EMPTY
        val percent = state.durationMs.takeIf { it > 0L }
            ?.let { (state.positionMs.coerceIn(0L, it) * 100.0 / it).roundToInt() }
        return NowPlayingWidgetModel(
            hasBook = true,
            title = state.currentTitle,
            author = state.currentAuthor,
            coverUrl = state.coverUrl,
            progressPercent = percent,
            isPlaying = state.showsPauseButton,
        )
    }
}
