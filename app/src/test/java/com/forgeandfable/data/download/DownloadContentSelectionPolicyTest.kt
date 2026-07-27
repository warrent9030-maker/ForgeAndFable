package com.forgeandfable.data.download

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
