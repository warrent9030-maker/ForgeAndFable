package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** idea-2026-10-29-2: Play on headphones resumes the last book after the app was killed. */
class PlaybackResumptionTest {
    private val dune = book(1, "Dune")
    private val messiah = book(2, "Dune Messiah")
    private val notes = book(3, "Field Notes", MediaType.EBOOK)

    // ── Which book ─────────────────────────────────────────────

    @Test
    fun theLastAudiobookResumesAtItsSavedPosition() {
        val target = PlaybackResumptionPolicy.choose(progress(dune, positionMs = 754_000, fraction = 0.4) to dune, null, null)

        assertEquals(ResumptionTarget(dune, 754_000, 0.4), target)
    }

    @Test
    fun aFinishedBookIsNotRestartedButTheUpNextPickIs() {
        val finished = progress(dune, positionMs = 9_000_000, fraction = 1.0, completed = true) to dune

        assertEquals(
            ResumptionTarget(messiah, 120_000, 0.02),
            PlaybackResumptionPolicy.choose(finished, messiah, progress(messiah, positionMs = 120_000, fraction = 0.02)),
        )
        assertEquals(ResumptionTarget(messiah, 0, 0.0), PlaybackResumptionPolicy.choose(finished, messiah, null))
    }

    @Test
    fun withNothingSuitableNothingResumes() {
        val finished = progress(dune, completed = true) to dune

        assertNull(PlaybackResumptionPolicy.choose(null, messiah, null))
        assertNull(PlaybackResumptionPolicy.choose(finished, null, null))
        assertNull(PlaybackResumptionPolicy.choose(finished, dune, null))
        assertNull(PlaybackResumptionPolicy.choose(finished, notes, null))
        assertNull(PlaybackResumptionPolicy.choose(finished, messiah, progress(messiah, completed = true)))
    }

    @Test
    fun theNewestAudiobookWinsAndEbooksAreSkipped() = runBlocking {
        val controller = controller(
            progress = listOf(
                progress(dune, positionMs = 1_000, updatedAt = 100),
                progress(notes, positionMs = 5, updatedAt = 300),
                progress(messiah, positionMs = 2_000, updatedAt = 200),
            ),
        )

        assertEquals(messiah, controller.target()?.item)
        assertEquals(2_000L, controller.target()?.positionMs)
    }

    // ── Loading ────────────────────────────────────────────────

    @Test
    fun theTargetIsLoadedPausedAtItsPosition() = runBlocking {
        val loads = mutableListOf<Pair<Long, Long>>()
        val controller = controller(progress = listOf(progress(dune, positionMs = 42_000)), loads = loads)

        assertEquals(dune, controller.loadTarget()?.item)
        assertEquals(listOf(dune.id to 42_000L), loads)
    }

    @Test
    fun aBookAlreadyOnThePlayerIsNotLoadedAgain() = runBlocking {
        val loads = mutableListOf<Pair<Long, Long>>()
        val controller = controller(progress = listOf(progress(dune)), loadedItemId = dune.id, loads = loads)

        assertEquals(dune, controller.loadTarget()?.item)
        assertTrue(loads.isEmpty())
    }

    @Test
    fun aBookThatCannotBePreparedResumesNothing() = runBlocking {
        val loads = mutableListOf<Pair<Long, Long>>()
        val controller = controller(
            progress = listOf(progress(dune)),
            prepared = AudiobookPreparationResult.DownloadRequired(dune),
            loads = loads,
        )

        assertNull(controller.loadTarget())
        assertTrue(loads.isEmpty())
    }

    @Test
    fun startingTheUpNextPickUsesItUp() = runBlocking {
        val loads = mutableListOf<Pair<Long, Long>>()
        val cleared = mutableListOf<Long>()
        val finished = progress(dune, positionMs = 9_000_000, fraction = 1.0, completed = true)

        val target = controller(listOf(finished), pickId = messiah.id, loads = loads, clearedPicks = cleared).loadTarget()

        assertEquals(messiah.id, target?.item?.id)
        assertEquals(listOf(messiah.id to 0L), loads)
        assertEquals(listOf(messiah.id), cleared)
    }

    @Test
    fun resumingTheLastBookKeepsTheUpNextPick() = runBlocking {
        val cleared = mutableListOf<Long>()

        controller(listOf(progress(dune, positionMs = 754_000)), pickId = messiah.id, clearedPicks = cleared).loadTarget()

        assertTrue(cleared.isEmpty())
    }

    @Test
    fun noHistoryResumesNothing() = runBlocking {
        assertNull(controller(progress = emptyList()).loadTarget())
    }

    private fun controller(
        progress: List<ProgressEntity>,
        pickId: Long? = null,
        loadedItemId: Long? = null,
        prepared: AudiobookPreparationResult? = null,
        loads: MutableList<Pair<Long, Long>> = mutableListOf(),
        clearedPicks: MutableList<Long> = mutableListOf(),
    ): PlaybackResumptionController {
        val items = listOf(dune, messiah, notes).associateBy { it.id }
        var pick = pickId
        return PlaybackResumptionController(
            allProgress = { progress },
            getItem = { items[it] },
            getProgress = { id -> progress.firstOrNull { it.libraryItemId == id } },
            upNextPickId = { pick },
            loadedItemId = { loadedItemId },
            prepare = { item ->
                prepared ?: AudiobookPreparationResult.Ready(AudiobookPlaybackPreparation(item, listOf("/books/${item.id}.m4b"), emptyList()))
            },
            load = { preparation, positionMs -> loads += preparation.source.id to positionMs },
            clearPick = { pick?.let(clearedPicks::add); pick = null },
        )
    }

    private fun progress(
        item: LibraryItemEntity,
        positionMs: Long = 0,
        fraction: Double = 0.1,
        completed: Boolean = false,
        updatedAt: Long = 1,
    ) = ProgressEntity(
        libraryItemId = item.id,
        positionMs = positionMs,
        progress = fraction,
        isCompleted = completed,
        lastUpdatedAt = updatedAt,
    )

    private fun book(id: Long, title: String, type: MediaType = MediaType.AUDIOBOOK) = LibraryItemEntity(
        id = id,
        title = title,
        author = "Frank Herbert",
        mediaType = type,
        format = if (type == MediaType.AUDIOBOOK) MediaFormat.M4B else MediaFormat.EPUB,
        source = ContentSource.LOCAL,
        sourceId = "local:$id",
    )
}
