package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobookSourceActionPolicyTest {
    @Test
    fun streamFirstPrimaryUsesRankedRecommendation() {
        val ranked = item("ranked")
        val recommendation = recommendation(ranked)

        val actions = AudiobookSourceActionPolicy.resolve(
            preference = AudiobookDeliveryPreference.STREAM_FIRST,
            source = ranked,
            resolvingSourceId = null,
            torBoxEnabled = true,
            realDebridEnabled = false,
        )

        assertEquals(AudiobookPrimarySourceAction.STREAM, actions.primaryAction)
        assertSame(ranked, AudiobookSourceActionPolicy.recommendedPlaybackCandidates(recommendation).single())
    }

    @Test
    fun downloadFirstPrimaryPreservesDownloadPath() {
        val source = item("download")

        val actions = AudiobookSourceActionPolicy.resolve(
            preference = AudiobookDeliveryPreference.DOWNLOAD_FIRST,
            source = source,
            resolvingSourceId = null,
            torBoxEnabled = true,
            realDebridEnabled = false,
        )

        assertEquals(AudiobookPrimarySourceAction.DOWNLOAD, actions.primaryAction)
        assertTrue(actions.downloadEnabled)
    }

    @Test
    fun exactAlternateRemainsExact() {
        val alternate = item("alternate")

        assertSame(alternate, AudiobookSourceActionPolicy.exactPlaybackSource(alternate))
    }

    @Test
    fun streamAndDownloadEnabledStatesAreIndependent() {
        val source = item("source")
        val resolving = AudiobookSourceActionPolicy.resolve(
            preference = AudiobookDeliveryPreference.STREAM_FIRST,
            source = source,
            resolvingSourceId = source.sourceId,
            torBoxEnabled = true,
            realDebridEnabled = false,
        )
        val noProvider = AudiobookSourceActionPolicy.resolve(
            preference = AudiobookDeliveryPreference.STREAM_FIRST,
            source = source,
            resolvingSourceId = null,
            torBoxEnabled = false,
            realDebridEnabled = false,
        )

        assertFalse(resolving.streamEnabled)
        assertTrue(resolving.downloadEnabled)
        assertTrue(noProvider.streamEnabled)
        assertFalse(noProvider.downloadEnabled)
    }

    @Test
    fun failureOffersOnlyExplicitRecoveryActions() {
        assertEquals(
            listOf(
                AudiobookStreamFailureAction.RETRY_STREAM,
                AudiobookStreamFailureAction.DOWNLOAD_THIS_SOURCE,
                AudiobookStreamFailureAction.CHOOSE_ANOTHER_VERSION,
            ),
            AudiobookSourceActionPolicy.failureActions,
        )
    }

    private fun recommendation(candidate: LibraryItemEntity) = SourceRecommendation(
        source = SourceResult("Ranked", listOf(candidate)),
        candidate = candidate,
        score = 100,
        confidence = "High confidence",
        summary = "Exact title",
    )

    private fun item(id: String) = LibraryItemEntity(
        title = "Book $id",
        author = "Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = id,
        remoteUrl = "magnet:?xt=urn:btih:$id",
    )
}
