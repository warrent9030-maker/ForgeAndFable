package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookPlaybackResult
import com.forgeandfable.domain.player.AudiobookStreamResult
import com.forgeandfable.domain.player.PlayerChapter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPlaybackControllerTest {
    @Test
    fun `success delegates chapters and updates now playing`() = runTest {
        val item = item()
        val chapters = listOf(PlayerChapter("Chapter 1", 0L, 10_000L))
        var delegated: Pair<LibraryItemEntity, List<PlayerChapter>>? = null
        var started = false
        val messages = mutableListOf<String>()
        val controller = controller(
            fetchChapters = { chapters },
            play = { item, _, received ->
                delegated = item to received
                AudiobookPlaybackResult.Started
            },
        )

        controller.play(item, onStarted = { started = true }, onMessage = messages::add)

        assertEquals(item, delegated?.first)
        assertEquals(chapters, delegated?.second)
        assertTrue(started)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun `typed unavailable shows provider snackbar without now playing`() = runTest {
        var started = false
        val messages = mutableListOf<String>()
        val controller = controller(
            play = { _, _, _ ->
                AudiobookPlaybackResult.Failed(AudiobookStreamResult.ProviderUnavailable("TorBox"))
            },
        )

        controller.play(item(), onStarted = { started = true }, onMessage = messages::add)

        assertEquals(false, started)
        assertEquals(
            listOf("TorBox is unavailable. Check its settings and try again."),
            messages,
        )
    }

    @Test
    fun `resolution failure shows safe reason message`() = runTest {
        val messages = mutableListOf<String>()
        val controller = controller(
            play = { _, _, _ ->
                AudiobookPlaybackResult.Failed(AudiobookStreamResult.ResolutionFailed("Unable to resolve audiobook audio."))
            },
        )

        controller.play(item(), onStarted = {}, onMessage = messages::add)

        assertEquals(listOf("Unable to resolve audiobook audio."), messages)
    }

    @Test
    fun `no playable audio shows distinct snackbar`() = runTest {
        val messages = mutableListOf<String>()
        val controller = controller(
            play = { _, _, _ ->
                AudiobookPlaybackResult.Failed(AudiobookStreamResult.NoPlayableAudio)
            },
        )

        controller.play(item(), onStarted = {}, onMessage = messages::add)

        assertEquals(listOf("No playable audiobook audio was found for this source."), messages)
    }

    @Test
    fun `chapter fetch exception shows unable snackbar and never delegates coordinator`() = runTest {
        var playCalls = 0
        var started = false
        val messages = mutableListOf<String>()
        val controller = controller(
            fetchChapters = { error("chapter service unavailable") },
            play = { _, _, _ ->
                playCalls++
                AudiobookPlaybackResult.Started
            },
        )

        controller.play(item(), onStarted = { started = true }, onMessage = messages::add)

        assertEquals(0, playCalls)
        assertEquals(false, started)
        assertEquals(listOf("Unable to play audiobook"), messages)
    }

    private fun controller(
        fetchChapters: suspend (LibraryItemEntity) -> List<PlayerChapter> = { emptyList() },
        play: suspend (LibraryItemEntity, List<LibraryItemEntity>, List<PlayerChapter>) -> AudiobookPlaybackResult,
    ) = LibraryPlaybackController(fetchChapters, play)

    private fun item() = LibraryItemEntity(
        id = 42,
        title = "Book",
        author = "Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "source",
    )
}
