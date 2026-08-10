package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.AudiobookPlaybackResult
import com.forgeandfable.domain.player.AudiobookStreamResult
import com.forgeandfable.domain.player.PlayerChapter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobookSourceActionPolicyTest {
    @Test fun `blank IDs use normalized remote URL identity`() {
        val first = item("").copy(sourceId = " ", remoteUrl = " HTTPS://Audio.Example/book.m4b#part ")
        val second = item("").copy(sourceId = "", remoteUrl = "https://audio.example/book.m4b")
        assertEquals(AudiobookSourceOperationIdentity.key(first), AudiobookSourceOperationIdentity.key(second))
    }

    @Test fun `same URL with different valid IDs remains distinct`() {
        val first = item("one").copy(remoteUrl = "https://audio.example/shared.m4b")
        val second = item("two").copy(remoteUrl = "https://audio.example/shared.m4b")
        assertFalse(AudiobookSourceOperationIdentity.key(first) == AudiobookSourceOperationIdentity.key(second))
    }

    @Test fun `direct stream candidate remains eligible without download provider`() {
        val source = item("direct").copy(remoteUrl = "https://audio.example/book.m4b")
        val actions = AudiobookSourceActionPolicy.resolve(
            AudiobookDeliveryPreference.STREAM_FIRST, source, null, false, false,
        )
        assertTrue(actions.streamEnabled)
        assertFalse(actions.downloadEnabled)
    }

    @Test fun `torbox multipart with parts and null file id is stream eligible`() {
        val parts = DebridAudioParts.encode(
            listOf(
                DebridAudioPart(1, "01.mp3", provider = DebridAudioProvider.TORBOX),
                DebridAudioPart(2, "02.mp3", provider = DebridAudioProvider.TORBOX),
            ),
        )
        val source = item("torbox:torrent:42").copy(
            source = ContentSource.TORBOX,
            torBoxTorrentId = 42,
            torBoxFileId = null,
            torBoxAudioParts = parts,
            remoteUrl = null,
        )
        assertTrue(AudiobookSourceActionPolicy.isStreamEligible(source))
        assertTrue(
            AudiobookSourceActionPolicy.resolve(
                AudiobookDeliveryPreference.STREAM_FIRST, source, null, true, false,
            ).streamEnabled,
        )
    }

    @Test fun `real debrid multipart with parts and null file id is stream eligible`() {
        val parts = DebridAudioParts.encode(
            listOf(
                DebridAudioPart(10, "a.mp3", provider = DebridAudioProvider.REAL_DEBRID),
                DebridAudioPart(11, "b.mp3", provider = DebridAudioProvider.REAL_DEBRID),
            ),
        )
        val source = item("rd:torrent").copy(
            source = ContentSource.REAL_DEBRID,
            realDebridTorrentId = "torrent-abc",
            realDebridFileId = null,
            torBoxAudioParts = parts,
            remoteUrl = null,
        )
        assertTrue(AudiobookSourceActionPolicy.isStreamEligible(source))
    }

    @Test fun `torbox without file id or parts is not stream eligible`() {
        val source = item("torbox:torrent:42").copy(
            source = ContentSource.TORBOX,
            torBoxTorrentId = 42,
            torBoxFileId = null,
            torBoxAudioParts = null,
            remoteUrl = null,
        )
        assertFalse(AudiobookSourceActionPolicy.isStreamEligible(source))
    }

    @Test fun `torbox single file id remains stream eligible`() {
        val source = item("torbox:torrent:42:9").copy(
            source = ContentSource.TORBOX,
            torBoxTorrentId = 42,
            torBoxFileId = 9,
            torBoxAudioParts = null,
            remoteUrl = null,
        )
        assertTrue(AudiobookSourceActionPolicy.isStreamEligible(source))
    }

    @Test fun `stream recommendation keeps trust order then filters structural eligibility`() {
        val target = item("target").copy(title = "The Book")
        val highButMetadataOnly = item("metadata").copy(title = "The Book", remoteUrl = null)
        val direct = item("direct").copy(title = "The Book", remoteUrl = "https://audio/book.m4b")
        val candidates = AudiobookSourceActionPolicy.recommendedPlaybackCandidates(
            target,
            listOf(SourceResult("ranked", listOf(highButMetadataOnly, direct))),
        )
        assertEquals(listOf(direct), candidates)
        assertNull(SourceRecommendationPolicy.recommend(target, listOf(SourceResult("ranked", listOf(direct))), false, false))
    }

    @Test fun `new stream owns state and cancelled old stream cannot clear or fail it`() = runTest {
        val states = mutableListOf<Pair<String?, String?>>()
        val runner = LatestOwnedOperation<String, String>(
            scope = this,
            onStarted = { states += it to null },
            onSucceeded = { key, value -> states += key to value },
            onFailed = { key, error -> states += key to error.message },
            onFinished = { key -> states += null to "finished:$key" },
        )
        val oldStarted = CompletableDeferred<Unit>()
        runner.launch("old") { oldStarted.complete(Unit); awaitCancellation() }
        oldStarted.await()
        runner.launch("new") { "new-result" }
        advanceUntilIdle()

        assertTrue(states.contains("new" to "new-result"))
        assertEquals(null to "finished:new", states.last())
        assertFalse(states.any { it.second == "finished:old" })
    }

    @Test fun `rapid override changes keep optimistic newest and ignore stale failure`() = runTest {
        val visible = mutableListOf<AudiobookDeliveryPreference?>()
        val failures = mutableListOf<String>()
        val runner = LatestOwnedOperation<AudiobookDeliveryPreference?, Unit>(
            scope = this,
            onStarted = { visible += it },
            onSucceeded = { _, _ -> Unit },
            onFailed = { _, error -> failures += error.message.orEmpty() },
            onFinished = {},
        )
        val firstStarted = CompletableDeferred<Unit>()
        runner.launch(AudiobookDeliveryPreference.DOWNLOAD_FIRST) {
            firstStarted.complete(Unit)
            try { awaitCancellation() } finally { throw IllegalStateException("stale") }
        }
        firstStarted.await()
        runner.launch(AudiobookDeliveryPreference.STREAM_FIRST) { Unit }
        advanceUntilIdle()

        assertEquals(AudiobookDeliveryPreference.STREAM_FIRST, visible.last())
        assertTrue(failures.isEmpty())
    }

    @Test fun `action controller routes recommended exact download and exact retry without auto download`() = runTest {
        val target = item("target")
        val ranked = item("ranked")
        val exact = item("exact")
        val chapters = listOf(PlayerChapter("Opening", 0L))
        val calls = mutableListOf<String>()
        val controller = AudiobookSourceActionController(
            playDefault = { actual, candidates, actualChapters ->
                assertSame(target, actual); assertEquals(listOf(ranked), candidates); assertEquals(chapters, actualChapters)
                calls += "default"; AudiobookPlaybackResult.Started
            },
            playExact = { actual, actualChapters ->
                assertSame(exact, actual); assertEquals(chapters, actualChapters)
                calls += "exact"; AudiobookPlaybackResult.Failed(AudiobookStreamResult.NoPlayableAudio)
            },
            addSource = { calls += "download:${it.sourceId}" },
        )

        controller.playRecommended(target, listOf(ranked), chapters)
        controller.playAlternate(exact, chapters)
        controller.retry(exact, chapters)
        assertEquals(listOf("default", "exact", "exact"), calls)
        controller.download(exact)
        assertEquals("download:exact", calls.last())
    }

    @Test fun `failure actions preserve explicit source list recovery choices`() {
        assertEquals(
            listOf(
                AudiobookStreamFailureAction.RETRY_STREAM,
                AudiobookStreamFailureAction.DOWNLOAD_THIS_SOURCE,
                AudiobookStreamFailureAction.CHOOSE_ANOTHER_VERSION,
            ),
            AudiobookSourceActionPolicy.failureActions,
        )
    }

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
