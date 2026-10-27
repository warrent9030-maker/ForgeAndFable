package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueCardPolicyTest {
    private fun item(
        mediaType: MediaType,
        format: MediaFormat,
        source: ContentSource = ContentSource.LOCAL,
        localPath: String? = "/data/imports/book",
    ) = LibraryItemEntity(
        title = "Alice",
        author = "Lewis Carroll",
        mediaType = mediaType,
        format = format,
        source = source,
        sourceId = "$source-$format",
        localFilePath = localPath,
    )

    private val localEpub = item(MediaType.EBOOK, MediaFormat.EPUB)
    private val localPdf = item(MediaType.EBOOK, MediaFormat.PDF)
    private val localMobi = item(MediaType.EBOOK, MediaFormat.MOBI)
    private val localAudiobook = item(MediaType.AUDIOBOOK, MediaFormat.MP3)
    private val debridAudiobook = item(MediaType.AUDIOBOOK, MediaFormat.M4B, ContentSource.TORBOX, localPath = null)

    @Test
    fun ebooksAreReadAndAudiobooksArePlayed() {
        listOf(localEpub, localPdf, localMobi).forEach {
            assertEquals("${it.format}", ContinueKind.READ, ContinueCardPolicy.kindFor(it))
        }
        listOf(localAudiobook, debridAudiobook).forEach {
            assertEquals("${it.source} ${it.format}", ContinueKind.LISTEN, ContinueCardPolicy.kindFor(it))
        }
    }

    /** A file in an ebook format is never handed to the audio player, whatever its media type says. */
    @Test
    fun anEbookFormatWinsOverAMislabelledMediaType() {
        assertEquals(ContinueKind.READ, ContinueCardPolicy.kindFor(item(MediaType.AUDIOBOOK, MediaFormat.EPUB)))
        assertEquals(ContinueKind.READ, ContinueCardPolicy.kindFor(item(MediaType.AUDIOBOOK, MediaFormat.AZW3)))
    }

    @Test
    fun labelsAndActionsFollowTheKind() {
        val read = ContinueCardPolicy.kindFor(localEpub)
        val listen = ContinueCardPolicy.kindFor(debridAudiobook)

        assertEquals("CONTINUE READING", ContinueCardPolicy.heading(read))
        assertEquals("Read Alice", ContinueCardPolicy.actionDescription(read, "Alice"))
        assertEquals("CONTINUE LISTENING", ContinueCardPolicy.heading(listen))
        assertEquals("Play Alice", ContinueCardPolicy.actionDescription(listen, "Alice"))
    }

    @Test
    fun recentSectionTitleFollowsWhatTheRowsHold() {
        assertEquals("Recently read", ContinueCardPolicy.recentSectionTitle(listOf(ContinueKind.READ, ContinueKind.READ)))
        assertEquals("Recently played", ContinueCardPolicy.recentSectionTitle(listOf(ContinueKind.LISTEN)))
        assertEquals(
            "Pick up where you left off",
            ContinueCardPolicy.recentSectionTitle(listOf(ContinueKind.READ, ContinueKind.LISTEN)),
        )
    }
}
