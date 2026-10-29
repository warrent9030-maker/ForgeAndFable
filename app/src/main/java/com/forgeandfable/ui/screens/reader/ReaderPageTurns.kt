package com.forgeandfable.ui.screens.reader

import android.view.KeyEvent
import kotlin.math.roundToInt

/** What a tap on the reading surface does. */
enum class ReaderTapAction { BACK, FORWARD, TOGGLE_CHROME }

/** One screen turn on a scrolled chapter. */
sealed interface ReaderScrollTurn {
    data class ScrollTo(val y: Int) : ReaderScrollTurn

    /** Already at the chapter's end (forward) or start (back). */
    data object ChapterEdge : ReaderScrollTurn
}

/**
 * Turning pages without scrolling, as Kindle, Play Books and Kobo do: tap the
 * left or right edge, or press a volume key (idea-2026-10-29-1).
 */
object ReaderPageTurns {
    /** Width of each edge zone, as a fraction of the page. */
    const val EDGE_ZONE = 0.25

    /** Kept from the previous screen so no line is lost between turns. */
    const val OVERLAP = 0.1

    /**
     * [xFraction] is where the tap landed across the page, 0 at the left.
     * Right-to-left books turn the other way, as a printed one does.
     */
    fun tapAction(xFraction: Double, tapToTurn: Boolean, rtl: Boolean = false): ReaderTapAction {
        if (!tapToTurn || xFraction.isNaN()) return ReaderTapAction.TOGGLE_CHROME
        val forwardEdge = if (rtl) xFraction < EDGE_ZONE else xFraction > 1 - EDGE_ZONE
        val backEdge = if (rtl) xFraction > 1 - EDGE_ZONE else xFraction < EDGE_ZONE
        return when {
            forwardEdge -> ReaderTapAction.FORWARD
            backEdge -> ReaderTapAction.BACK
            else -> ReaderTapAction.TOGGLE_CHROME
        }
    }

    /**
     * One screen forward or back from [scrollY], less [OVERLAP]; at the
     * chapter's end or start the caller moves to the next or previous chapter.
     */
    fun scrollTurn(scrollY: Int, maxScroll: Int, viewportHeight: Int, forward: Boolean): ReaderScrollTurn {
        val step = (viewportHeight * (1 - OVERLAP)).roundToInt().coerceAtLeast(1)
        return if (forward) {
            if (scrollY >= maxScroll - EDGE_SLOP_PX) ReaderScrollTurn.ChapterEdge
            else ReaderScrollTurn.ScrollTo(minOf(scrollY + step, maxScroll))
        } else {
            if (scrollY <= EDGE_SLOP_PX) ReaderScrollTurn.ChapterEdge
            else ReaderScrollTurn.ScrollTo(maxOf(scrollY - step, 0))
        }
    }

    /** Volume down turns forward and volume up back; any other key is not ours. */
    fun volumeKeyDirection(keyCode: Int): Boolean? = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_DOWN -> true
        KeyEvent.KEYCODE_VOLUME_UP -> false
        else -> null
    }

    /** While anything is playing the volume keys stay as volume. */
    fun volumeKeysTurnPages(settingOn: Boolean, readAloudPlaying: Boolean, audiobookPlaying: Boolean): Boolean =
        settingOn && !readAloudPlaying && !audiobookPlaying

    /** Scroll positions are whole pixels and the last one can stop a pixel short. */
    private const val EDGE_SLOP_PX = 2
}

/**
 * The open reader's claim on the volume keys. The reader registers while it is
 * on screen; MainActivity asks it before Android changes the volume.
 */
object ReaderVolumeKeys {
    interface Handler {
        /** True when the keys should turn pages right now. */
        fun active(): Boolean
        fun turn(forward: Boolean)
    }

    @Volatile var handler: Handler? = null

    /**
     * True when [keyCode] was taken as a page turn. Both the press and the
     * release are taken, so the volume never changes; a held key turns once.
     */
    fun dispatch(keyCode: Int, action: Int, repeatCount: Int): Boolean {
        val forward = ReaderPageTurns.volumeKeyDirection(keyCode) ?: return false
        val current = handler?.takeIf { it.active() } ?: return false
        if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) current.turn(forward)
        return true
    }
}
