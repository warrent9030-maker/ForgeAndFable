package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The defect these guard against: every distinct preparation failure used to
 * reach the user as the same "Debrid is still preparing this torrent. Tap
 * Stream again in a moment." — including a torrent the provider had explicitly
 * reported as failed, where retrying could never work.
 */
class DebridStreamPreparationMessagesTest {

    @Test
    fun everyOutcomeGetsItsOwnMessage() {
        val messages = outcomes().map { DebridStreamPreparationMessages.message(it) }
        assertEquals(
            "each preparation outcome must be distinguishable to the user",
            messages.size,
            messages.distinct().size,
        )
    }

    @Test
    fun providerFailureSaysSoAndDoesNotOfferRetry() {
        val failed = DebridStreamPreparation.ProviderFailed("dead torrent, no seeders")
        val message = DebridStreamPreparationMessages.message(failed)

        assertTrue(message.contains("failed on the provider"))
        assertTrue(message.contains("dead torrent, no seeders"))
        assertFalse(
            "the provider already said this cannot work; a Retry button would be a lie",
            DebridStreamPreparationMessages.allowsRetry(failed),
        )
    }

    @Test
    fun backgroundPreparationTellsTheUserTheyCanLeave() {
        val preparing = DebridStreamPreparation.PreparingInBackground(
            item = item(),
            provider = DebridCacheProvider.TORBOX,
            startedAt = 0L,
        )
        val message = DebridStreamPreparationMessages.message(preparing)

        assertTrue(message.contains("TorBox"))
        assertTrue(message.contains("background"))
        // The wait continues without them, so re-tapping Stream buys nothing.
        assertFalse(DebridStreamPreparationMessages.allowsRetry(preparing))
    }

    @Test
    fun elapsedTimeIsReportedInWholeMinutesOnceThereIsOneToReport() {
        val preparing = DebridStreamPreparation.PreparingInBackground(
            item = item(),
            provider = DebridCacheProvider.REAL_DEBRID,
            startedAt = 0L,
        )

        assertFalse(
            DebridStreamPreparationMessages.message(preparing, elapsedMillis = 30_000L)
                .contains("so far"),
        )
        assertTrue(
            DebridStreamPreparationMessages.message(preparing, elapsedMillis = 60_000L)
                .contains("1 minute so far"),
        )
        assertTrue(
            DebridStreamPreparationMessages.message(preparing, elapsedMillis = 185_000L)
                .contains("3 minutes so far"),
        )
    }

    @Test
    fun onlyTheOutcomesAnotherTapCouldFixOfferRetry() {
        assertTrue(
            DebridStreamPreparationMessages.allowsRetry(
                DebridStreamPreparation.SubmissionFailed("TorBox returned HTTP 503"),
            ),
        )
        assertTrue(DebridStreamPreparationMessages.allowsRetry(DebridStreamPreparation.NotConfigured))

        assertFalse(DebridStreamPreparationMessages.allowsRetry(DebridStreamPreparation.NoPlayableFiles()))
        assertFalse(DebridStreamPreparationMessages.allowsRetry(DebridStreamPreparation.NotStreamable))
        assertFalse(
            DebridStreamPreparationMessages.allowsRetry(DebridStreamPreparation.Ready(item())),
        )
    }

    @Test
    fun submissionFailureCarriesTheProviderErrorThroughUnchanged() {
        // This is the message the coordinator already had and used to lose: the
        // caller overwrote it with the generic "still preparing" text.
        val detail = "Failed to queue torrent on TorBox: 403 Forbidden"
        assertEquals(
            detail,
            DebridStreamPreparationMessages.message(DebridStreamPreparation.SubmissionFailed(detail)),
        )
    }

    private fun outcomes(): List<DebridStreamPreparation> = listOf(
        DebridStreamPreparation.Ready(item()),
        DebridStreamPreparation.PreparingInBackground(item(), DebridCacheProvider.TORBOX, 0L),
        DebridStreamPreparation.ProviderFailed("dead torrent"),
        DebridStreamPreparation.NoPlayableFiles(),
        DebridStreamPreparation.NeedsFileChoice(item(), "7", DebridCacheProvider.TORBOX),
        DebridStreamPreparation.NotConfigured,
        DebridStreamPreparation.SubmissionFailed("TorBox rejected the magnet"),
        DebridStreamPreparation.NotStreamable,
    )

    private fun item(): LibraryItemEntity = LibraryItemEntity(
        title = "The Hobbit",
        author = "J.R.R. Tolkien",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "hobbit",
        remoteUrl = "magnet:?xt=urn:btih:abc",
    )
}
