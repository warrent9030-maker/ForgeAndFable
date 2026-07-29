package com.forgeandfable.domain.player

import androidx.media3.common.MediaItem
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarMediaRequestControllerTest {
    @Test
    fun `browse children retain books with stable metadata ids without preparing playback`() = runTest {
        val books = listOf(item(11), item(12).copy(localFilePath = "/books/local.m4b"))
        var preparationCalls = 0
        val controller = controller(
            items = books + item(13).copy(mediaType = MediaType.EBOOK),
            prepare = {
                preparationCalls++
                error("Browse must not prepare playback")
            },
        )

        val children = controller.getChildren()

        assertEquals(listOf("11", "12"), children.map(MediaItem::mediaId))
        assertEquals(books.map(LibraryItemEntity::title), children.map { it.mediaMetadata.title })
        assertTrue(children.all { it.localConfiguration == null })
        assertEquals(0, preparationCalls)
    }

    @Test
    fun `get item with local file remains metadata only and does not prepare playback`() = runTest {
        val local = item(21).copy(localFilePath = "/books/local.m4b")
        var preparationCalls = 0
        val controller = controller(
            items = listOf(local),
            prepare = {
                preparationCalls++
                error("Browse must not prepare playback")
            },
        )

        val result = controller.getItem(local.id)

        assertEquals("21", result?.mediaId)
        assertEquals(local.title, result?.mediaMetadata?.title)
        assertNull(result?.localConfiguration)
        assertEquals(0, preparationCalls)
    }

    @Test
    fun `set and add unavailable audiobook return no invalid playable item`() = runTest {
        val book = item(31)
        var preparationCalls = 0
        val controller = controller(
            items = listOf(book),
            prepare = {
                preparationCalls++
                AudiobookPreparationResult.Failed(AudiobookStreamResult.ProviderUnavailable("TorBox"))
            },
        )
        val request = CarBrowseMediaPolicy.build(book)

        val set = controller.setMediaItems(listOf(request), 0, 0L)
        val added = controller.addMediaItems(listOf(request))

        assertTrue(set.items.isEmpty())
        assertEquals(0, set.startIndex)
        assertEquals(0L, set.startPositionMs)
        assertTrue(added.isEmpty())
        assertEquals(2, preparationCalls)
    }

    @Test
    fun `prepared car playback forwards refresh identity and durations to player boundary`() = runTest {
        val book = item(41)
        val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, "torrent", listOf("7", "8"), partDurationsMs = listOf(100L, 200L))
        var started: Triple<AudiobookPlaybackPreparation, Long, StreamRefreshDescriptor?>? = null
        val controller = controller(items = listOf(book), prepare = { AudiobookPreparationResult.Ready(AudiobookPlaybackPreparation(book, listOf("https://a/1", "https://a/2"), listOf(100L, 200L), descriptor)) }, startPlayback = { preparation, position, refreshDescriptor -> started = Triple(preparation, position, refreshDescriptor) })
        val result = controller.setMediaItems(listOf(CarBrowseMediaPolicy.build(book)), 0, 0L)
        assertEquals(0L, started!!.second)
        assertEquals(descriptor, started!!.first.refreshDescriptor)
        assertEquals(descriptor, started!!.third)
        assertEquals(listOf(100L, 200L), started!!.first.partDurationsMs)
        assertEquals(0, result.startIndex)
        assertEquals(0L, result.startPositionMs)
    }

    private fun controller(
        items: List<LibraryItemEntity>,
        prepare: suspend (LibraryItemEntity) -> AudiobookPreparationResult,
        startPlayback: (suspend (AudiobookPlaybackPreparation, Long, StreamRefreshDescriptor?) -> Unit)? = null,
    ) = CarMediaRequestController(
        observeItems = { items },
        getItem = { id -> items.firstOrNull { it.id == id } },
        getProgressMs = { null },
        prepare = prepare,
        startPlayback = startPlayback,
    )

    private fun item(id: Long) = LibraryItemEntity(
        id = id,
        title = "Book $id",
        author = "Author",
        coverUrl = null,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "source-$id",
    )
}
