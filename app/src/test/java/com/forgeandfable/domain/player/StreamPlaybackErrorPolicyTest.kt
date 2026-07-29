package com.forgeandfable.domain.player

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import android.net.Uri
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPlaybackErrorPolicyTest {
    @Test fun `refreshes 401 403 and 404 once when identity exists`() {
        listOf(401, 403, 404).forEach { code ->
            assertTrue(StreamPlaybackErrorPolicy.shouldRefresh(httpError(code), true, false))
        }
    }

    @Test fun `does not refresh without identity or after retry`() {
        val error = httpError(401)
        assertFalse(StreamPlaybackErrorPolicy.shouldRefresh(error, false, false))
        assertFalse(StreamPlaybackErrorPolicy.shouldRefresh(error, true, true))
    }

    @Test fun `does not refresh generic io or decoder errors`() {
        assertFalse(StreamPlaybackErrorPolicy.shouldRefresh(
            PlaybackException("io", java.io.IOException("offline"), PlaybackException.ERROR_CODE_IO_UNSPECIFIED), true, false,
        ))
        assertFalse(StreamPlaybackErrorPolicy.shouldRefresh(
            PlaybackException("decoder", null, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED), true, false,
        ))
    }

    private fun httpError(code: Int): PlaybackException {
        val source = HttpDataSource.InvalidResponseCodeException(
            code, "status", null, emptyMap(), DataSpec(Uri.parse("https://example.test/audio")), byteArrayOf(),
        )
        return ExoPlaybackException.createForSource(source, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
    }
}
