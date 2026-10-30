package com.forgeandfable.ui.widget

import com.forgeandfable.domain.player.PlaybackPhase
import com.forgeandfable.domain.player.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingWidgetMapperTest {
    private val playing = PlaybackState(
        isPlaying = true,
        playWhenReady = true,
        phase = PlaybackPhase.PLAYING,
        currentTitle = "Dune",
        currentAuthor = "Frank Herbert",
        coverUrl = "file:///data/artwork/cover.jpg",
        positionMs = 1_234_000,
        durationMs = 10_000_000,
        libraryItemId = 7,
    )

    @Test
    fun aPlayingBookShowsItsDetailsAndPause() {
        val model = NowPlayingWidgetMapper.from(playing)

        assertTrue(model.hasBook)
        assertEquals("Dune", model.title)
        assertEquals("Frank Herbert", model.author)
        assertEquals("file:///data/artwork/cover.jpg", model.coverUrl)
        assertEquals(12, model.progressPercent)
        assertTrue(model.isPlaying)
        assertEquals("Pause Dune", model.playPauseDescription)
        assertEquals("12% listened", model.progressDescription)
    }

    @Test
    fun pausedEndedOrIdleShowsPlay() {
        listOf(
            playing.copy(isPlaying = false, playWhenReady = false, phase = PlaybackPhase.PAUSED),
            playing.copy(isPlaying = false, phase = PlaybackPhase.ENDED),
            playing.copy(isPlaying = false, phase = PlaybackPhase.IDLE),
        ).forEach { state ->
            val model = NowPlayingWidgetMapper.from(state)
            assertFalse(state.phase.name, model.isPlaying)
            assertEquals("Play Dune", model.playPauseDescription)
        }
    }

    @Test
    fun withNothingLoadedTheWidgetIsEmpty() {
        assertEquals(NowPlayingWidgetModel.EMPTY, NowPlayingWidgetMapper.from(PlaybackState()))
        assertEquals(NowPlayingWidgetModel.EMPTY, NowPlayingWidgetMapper.from(playing.copy(libraryItemId = null)))
        assertFalse(NowPlayingWidgetModel.EMPTY.hasBook)
        assertEquals("Nothing playing", NowPlayingWidgetModel.EMPTY.title)
    }

    @Test
    fun progressIsWholePercentSoSecondsDoNotRedrawTheWidget() {
        val a = NowPlayingWidgetMapper.from(playing.copy(positionMs = 1_234_000))
        val b = NowPlayingWidgetMapper.from(playing.copy(positionMs = 1_239_000))

        assertEquals(a, b)
        assertNull(NowPlayingWidgetMapper.from(playing.copy(durationMs = 0)).progressPercent)
        assertEquals(100, NowPlayingWidgetMapper.from(playing.copy(positionMs = 20_000_000)).progressPercent)
    }
}
