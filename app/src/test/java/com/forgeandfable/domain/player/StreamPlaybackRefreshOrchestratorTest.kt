package com.forgeandfable.domain.player

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import android.net.Uri
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPlaybackRefreshOrchestratorTest {
    @Test
    fun `recover captures position refreshes once and passes refreshed playable to loader`() = runTest {
        val session = StreamRefreshSessionController()
        val descriptor = StreamRefreshDescriptor(
            StreamRefreshDescriptor.SourceType.REAL_DEBRID,
            "torrent",
            listOf("7"),
            partDurationsMs = listOf(10_000L, 20_000L),
        )
        session.beginExplicitLoad(descriptor)
        val playable = AudiobookStreamResult.Playable(
            urls = listOf("https://controlled.test/fresh-1", "https://controlled.test/fresh-2"),
            stablePartIds = listOf("1", "2"),
            partDurationsMs = listOf(10_000L, 20_000L),
            refreshDescriptor = descriptor,
        )
        var refreshes = 0
        var loaded: AudiobookStreamResult.Playable? = null
        var capturedPosition = -1L
        val orchestrator = StreamPlaybackRefreshOrchestrator(session)

        assertTrue(orchestrator.recover(
            httpError(401),
            currentBookPosition = { 12_345L },
            refresh = { refreshes++; playable },
            loadAndSeek = { value, position, _ -> loaded = value; capturedPosition = position },
            playWhenReady = true,
        ))
        assertEquals(1, refreshes)
        assertEquals(playable, loaded)
        assertEquals(12_345L, capturedPosition)
        assertFalse(orchestrator.recover(
            httpError(401), { 99_999L },
            refresh = { refreshes++; playable },
            loadAndSeek = { _, _, _ -> error("second refresh must not load") },
            playWhenReady = true,
        ))
        assertEquals(1, refreshes)
    }

    @Test
    fun `recover rejects non expiry errors and missing session descriptor without loading`() = runTest {
        val noDescriptor = StreamPlaybackRefreshOrchestrator(StreamRefreshSessionController())
        var calls = 0
        val loader: suspend (AudiobookStreamResult.Playable, Long, Long) -> Unit = { _, _, _ -> calls++ }
        assertFalse(noDescriptor.recover(httpError(500), { 1L }, { error("must not resolve") }, loader, false))

        val session = StreamRefreshSessionController()
        session.beginExplicitLoad(null)
        val orchestrator = StreamPlaybackRefreshOrchestrator(session)
        assertFalse(orchestrator.recover(httpError(401), { 1L }, { error("must not resolve") }, loader, false))
        assertEquals(0, calls)
    }

    private fun httpError(code: Int): PlaybackException {
        val source = HttpDataSource.InvalidResponseCodeException(
            code,
            "status",
            null,
            emptyMap(),
            DataSpec(Uri.parse("https://controlled.test/audio")),
            byteArrayOf(),
        )
        return ExoPlaybackException.createForSource(source, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
    }
}
