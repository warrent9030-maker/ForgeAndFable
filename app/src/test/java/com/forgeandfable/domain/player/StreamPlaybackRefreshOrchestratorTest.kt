package com.forgeandfable.domain.player

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPlaybackRefreshOrchestratorTest {
    @Test
    fun `manager-owned PlayerRefreshBoundary invokes resolve load and seek once for expiry`() = runTest {
        val session = StreamRefreshSessionController()
        val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, "torrent", listOf("7"))
        session.beginExplicitLoad(descriptor)
        val playable = AudiobookStreamResult.Playable(listOf("https://controlled.test/fresh"), stablePartIds = listOf("7"), partDurationsMs = listOf(10_000L), refreshDescriptor = descriptor)
        var resolved = 0
        var loaded = 0
        var seekPosition = -1L
        val boundary = PlayerRefreshBoundary(session)
        assertTrue(boundary.recover(httpError(401), { 42_500L }, { resolved++; playable }, { _, position, _ -> loaded++; seekPosition = position }))
        assertEquals(1, resolved)
        assertEquals(1, loaded)
        assertEquals(42_500L, seekPosition)
        assertFalse(boundary.recover(httpError(403), { 99_000L }, { resolved++; playable }, { _, _, _ -> loaded++ }))
        assertEquals(1, resolved)
        assertEquals(1, loaded)
    }

    @Test
    fun `manager boundary covers 404 and rejects non expiry and stale generation`() = runTest {
        val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, "torrent", listOf("7"))
        val session = StreamRefreshSessionController().also { it.beginExplicitLoad(descriptor) }
        val boundary = PlayerRefreshBoundary(session)
        var loads = 0
        val playable = AudiobookStreamResult.Playable(listOf("https://controlled.test/fresh"), stablePartIds = listOf("7"), partDurationsMs = listOf(10_000L), refreshDescriptor = descriptor)
        assertTrue(boundary.recover(httpError(404), { 1L }, { playable }, { _, _, _ -> loads++ }))
        assertEquals(1, loads)
        assertFalse(boundary.recover(httpError(500), { 2L }, { playable }, { _, _, _ -> loads++ }))
        val staleSession = StreamRefreshSessionController()
        staleSession.beginExplicitLoad(descriptor)
        val staleBoundary = PlayerRefreshBoundary(staleSession)
        staleSession.beginExplicitLoad(null)
        assertFalse(staleBoundary.recover(httpError(401), { 3L }, { playable }, { _, _, _ -> loads++ }))
    }

    @Test
    fun `boundary propagates cancellation`() = runTest {
        val descriptor = StreamRefreshDescriptor(StreamRefreshDescriptor.SourceType.REAL_DEBRID, "torrent", listOf("7"))
        val session = StreamRefreshSessionController().also { it.beginExplicitLoad(descriptor) }
        val boundary = PlayerRefreshBoundary(session)
        val cancellation = kotlinx.coroutines.CancellationException("cancel")
        var thrown = false
        try {
            boundary.recover(httpError(401), { 4L }, { throw cancellation }, { _, _, _ -> })
        } catch (actual: kotlinx.coroutines.CancellationException) {
            thrown = actual === cancellation
        }
        assertTrue(thrown)
    }

    private fun httpError(code: Int): PlaybackException {
        val source = HttpDataSource.InvalidResponseCodeException(code, "status", null, emptyMap(), DataSpec(Uri.parse("https://controlled.test/audio")), byteArrayOf())
        return ExoPlaybackException.createForSource(source, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
    }
}
