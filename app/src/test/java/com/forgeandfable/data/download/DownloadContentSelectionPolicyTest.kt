package com.forgeandfable.data.download

import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadContentSelectionPolicyTest {
    @Test
    fun audiobookRequestDoesNotFallBackToSolePdf() {
        val result = DownloadContentSelectionPolicy.select(
            requestedMediaType = MediaType.AUDIOBOOK,
            files = listOf(DownloadContentCandidate(1, MediaType.EBOOK)),
        )
        assertEquals(DownloadContentSelection.Incompatible, result)
    }

    @Test
    fun audiobookRequestIgnoresSupplementalPdfAndGroupsAudio() {
        val result = DownloadContentSelectionPolicy.select(
            requestedMediaType = MediaType.AUDIOBOOK,
            files = listOf(
                DownloadContentCandidate(1, MediaType.EBOOK),
                DownloadContentCandidate(2, MediaType.AUDIOBOOK),
                DownloadContentCandidate(3, MediaType.AUDIOBOOK),
            ),
        )
        assertEquals(DownloadContentSelection.GroupedAudio(listOf(2, 3)), result)
    }

    @Test
    fun ebookShippedAsEpubAndKindleFormatsTakesTheEpub() {
        val result = DownloadContentSelectionPolicy.select(
            requestedMediaType = MediaType.EBOOK,
            files = listOf(
                DownloadContentCandidate(1, MediaType.EBOOK, MediaFormat.AZW3),
                DownloadContentCandidate(2, MediaType.EBOOK, MediaFormat.EPUB),
                DownloadContentCandidate(3, MediaType.EBOOK, MediaFormat.MOBI),
            ),
        )
        assertEquals(DownloadContentSelection.Single(2), result)
    }

    @Test
    fun severalEpubsStillAskButWithoutTheKindleCopies() {
        val result = DownloadContentSelectionPolicy.select(
            requestedMediaType = MediaType.EBOOK,
            files = listOf(
                DownloadContentCandidate(1, MediaType.EBOOK, MediaFormat.EPUB),
                DownloadContentCandidate(2, MediaType.EBOOK, MediaFormat.AZW3),
                DownloadContentCandidate(3, MediaType.EBOOK, MediaFormat.EPUB),
                DownloadContentCandidate(4, MediaType.EBOOK, MediaFormat.PDF),
            ),
        )
        assertEquals(DownloadContentSelection.Choose(listOf(1, 3, 4)), result)
    }

    @Test
    fun kindleFormatsAreKeptWhenThereIsNoEpub() {
        val result = DownloadContentSelectionPolicy.select(
            requestedMediaType = MediaType.EBOOK,
            files = listOf(
                DownloadContentCandidate(1, MediaType.EBOOK, MediaFormat.AZW3),
                DownloadContentCandidate(2, MediaType.EBOOK, MediaFormat.MOBI),
            ),
        )
        assertEquals(DownloadContentSelection.Choose(listOf(1, 2)), result)
    }

    /** A file the reader already picked is respected even when an EPUB sits beside it. */
    @Test
    fun persistedKindleSelectionStillWins() {
        val result = DownloadContentSelectionPolicy.select(
            requestedMediaType = MediaType.EBOOK,
            files = listOf(
                DownloadContentCandidate(1, MediaType.EBOOK, MediaFormat.AZW3),
                DownloadContentCandidate(2, MediaType.EBOOK, MediaFormat.EPUB),
            ),
            selectedFileId = 1,
        )
        assertEquals(DownloadContentSelection.Single(1), result)
    }

    @Test
    fun incompatiblePersistedSelectionCannotOverrideRequestedType() {
        val result = DownloadContentSelectionPolicy.select(
            requestedMediaType = MediaType.AUDIOBOOK,
            files = listOf(
                DownloadContentCandidate(1, MediaType.EBOOK),
                DownloadContentCandidate(2, MediaType.AUDIOBOOK),
            ),
            selectedFileId = 1,
        )
        assertEquals(DownloadContentSelection.Single(2), result)
    }
}
