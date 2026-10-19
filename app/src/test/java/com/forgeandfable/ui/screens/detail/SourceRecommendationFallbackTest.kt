package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceRecommendationFallbackTest {
    @Test fun titleOnlyFallbackCannotBeAutomaticStreamOrDownloadChoice() {
        val target = item("Dune", "Frank Herbert", "target")
        val broad = item("Dune", "Frank Herbert", "broad")
        val source = SourceResult("Test", listOf(broad), usedFallback = true)

        assertTrue(SourceRecommendationPolicy.recommend(target, listOf(source), true, false) == null)
        assertTrue(AudiobookSourceActionPolicy.recommendedPlaybackCandidates(target, listOf(source)).isEmpty())
    }

    @Test fun exactTitleIsAllowedButDifferentWorkTitlesAreRejected() {
        val target = item("Dune", "Frank Herbert", "target")
        val exact = SourceResult("Test", listOf(item("Dune", "Frank Herbert", "exact")))
        assertTrue(SourceRecommendationPolicy.recommend(target, listOf(exact), true, false) != null)

        val duke = SourceResult("Test", listOf(item("Dune Duke of Caladan", "Brian Herbert", "duke")))
        val dreamer = SourceResult("Test", listOf(item("Dreamer of Dune", "Frank Herbert", "dreamer")))
        assertTrue(SourceRecommendationPolicy.recommend(target, listOf(duke), true, false) == null)
        assertTrue(SourceRecommendationPolicy.recommend(target, listOf(dreamer), true, false) == null)
        val messiah = SourceResult("Test", listOf(item("Dune Messiah", "Frank Herbert", "messiah")))
        val mismatchedExact = SourceResult("Test", listOf(item("Dune", "Brian Herbert", "mismatch")))
        assertTrue(SourceRecommendationPolicy.recommend(target, listOf(messiah), true, false) == null)
        assertTrue(SourceRecommendationPolicy.recommend(target, listOf(mismatchedExact), true, false) == null)
        val sequelRecording = SourceResult("Test", listOf(item("Dune Messiah Unabridged", "Frank Herbert", "sequel")))
        assertTrue(SourceRecommendationPolicy.recommend(target, listOf(sequelRecording), true, false) == null)
        val fullCast = SourceResult("Test", listOf(item("Dune Full Cast Edition", "Frank Herbert", "fullcast")))
        assertTrue(SourceRecommendationPolicy.recommend(target, listOf(fullCast), true, false) != null)
    }

    private fun item(title: String, author: String, id: String) = LibraryItemEntity(
        title = title,
        author = author,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.MP3,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = id,
        remoteUrl = "https://example.com/$id.mp3",
    )
}
