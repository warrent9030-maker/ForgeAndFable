package com.forgeandfable.domain.player

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPlaybackRefreshOrchestratorTest {
    @Test
    fun `manager recovery path preserves true playWhenReady and only recovers once`() = runTest {
        val descriptor = descriptor()
        val playable = playable(descriptor)
        val port = RecordingRecoveryPort(positionMs = 42_500L, result = playable)
        val recovery = ForgePlayerManager.createPlayerErrorRecoveryControllerForTest(port)
        recovery.beginExplicitLoad(descriptor)

        assertEquals(PlaybackRecoveryOutcome.RECOVERED, recovery.recover(httpError(401), playWhenReady = true))
        assertEquals(1, port.resolveCount)
        assertEquals(
            PlayerRecoveryLoadRequest(playable, positionMs = 42_500L, generation = 1L, playWhenReady = true),
            port.loads.single(),
        )

        assertEquals(PlaybackRecoveryOutcome.NOT_ELIGIBLE, recovery.recover(httpError(403), playWhenReady = false))
        assertEquals(1, port.resolveCount)
        assertEquals(1, port.loads.size)
    }

    @Test
    fun `manager recovery path preserves false playWhenReady and accepts 404`() = runTest {
        val descriptor = descriptor()
        val playable = playable(descriptor)
        val port = RecordingRecoveryPort(positionMs = 9_000L, result = playable)
        val recovery = ForgePlayerManager.createPlayerErrorRecoveryControllerForTest(port)
        recovery.beginExplicitLoad(descriptor)

        assertEquals(PlaybackRecoveryOutcome.RECOVERED, recovery.recover(httpError(404), playWhenReady = false))

        assertFalse(port.loads.single().playWhenReady)
        assertEquals(PlaybackRecoveryOutcome.NOT_ELIGIBLE, recovery.recover(httpError(500), playWhenReady = true))
        assertEquals(1, port.resolveCount)
    }

    @Test
    fun `manager recovery path propagates cancellation`() = runTest {
        val descriptor = descriptor()
        val cancellation = CancellationException("cancel")
        val port = object : PlayerErrorRecoveryPort {
            override fun currentBookPositionMs() = 4L
            override suspend fun resolve(descriptor: StreamRefreshDescriptor): AudiobookStreamResult = throw cancellation
            override suspend fun load(request: PlayerRecoveryLoadRequest) = Unit
        }
        val recovery = ForgePlayerManager.createPlayerErrorRecoveryControllerForTest(port)
        recovery.beginExplicitLoad(descriptor)

        var thrown = false
        try {
            recovery.recover(httpError(401), playWhenReady = true)
        } catch (actual: CancellationException) {
            thrown = actual === cancellation
        }
        assertTrue(thrown)
    }

    @Test
    fun `failed refresh is terminal and cannot consume another automatic refresh`() = runTest {
        val port = RecordingRecoveryPort(9000L, AudiobookStreamResult.NoPlayableAudio)
        val recovery = ForgePlayerManager.createPlayerErrorRecoveryControllerForTest(port)
        recovery.beginExplicitLoad(descriptor())
        assertEquals(PlaybackRecoveryOutcome.FAILED, recovery.recover(httpError(401), true))
        assertEquals(PlaybackRecoveryOutcome.NOT_ELIGIBLE, recovery.recover(httpError(401), true))
        assertEquals(1, port.resolveCount)
        assertTrue(port.loads.isEmpty())
    }

    @Test
    fun `failed old refresh cannot fail a newly selected book`() = runTest {
        val session = StreamRefreshSessionController()
        val port = object : PlayerErrorRecoveryPort {
            override fun currentBookPositionMs() = 1L
            override suspend fun resolve(descriptor: StreamRefreshDescriptor): AudiobookStreamResult {
                session.beginExplicitLoad(null)
                return AudiobookStreamResult.NoPlayableAudio
            }
            override suspend fun load(request: PlayerRecoveryLoadRequest) = error("Must not load old book")
        }
        val recovery = ForgePlayerErrorRecoveryController(session, port)
        recovery.beginExplicitLoad(descriptor())
        assertEquals(PlaybackRecoveryOutcome.SUPERSEDED, recovery.recover(httpError(401), true))
    }

    private class RecordingRecoveryPort(
        private val positionMs: Long,
        private val result: AudiobookStreamResult,
    ) : PlayerErrorRecoveryPort {
        var resolveCount = 0
        val loads = mutableListOf<PlayerRecoveryLoadRequest>()

        override fun currentBookPositionMs() = positionMs
        override suspend fun resolve(descriptor: StreamRefreshDescriptor): AudiobookStreamResult {
            resolveCount++
            return result
        }
        override suspend fun load(request: PlayerRecoveryLoadRequest) {
            loads += request
        }
    }

    private fun descriptor() = StreamRefreshDescriptor(
        StreamRefreshDescriptor.SourceType.REAL_DEBRID,
        "torrent",
        listOf("7"),
    )

    private fun playable(descriptor: StreamRefreshDescriptor) = AudiobookStreamResult.Playable(
        urls = listOf("https://controlled.test/fresh"),
        stablePartIds = listOf("7"),
        partDurationsMs = listOf(10_000L),
        refreshDescriptor = descriptor,
    )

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
