package com.forgeandfable.domain.player

import com.forgeandfable.domain.player.AudiobookDeliveryPreference.DOWNLOAD_FIRST
import com.forgeandfable.domain.player.AudiobookDeliveryPreference.STREAM_FIRST
import org.junit.Assert.assertEquals
import org.junit.Test

class AudiobookDeliveryPreferenceResolverTest {
    @Test
    fun `null stored preference safely defaults to stream first`() {
        assertEquals(STREAM_FIRST, AudiobookDeliveryPreference.fromStorage(null))
    }

    @Test
    fun `unknown stored preference safely defaults to stream first`() {
        assertEquals(STREAM_FIRST, AudiobookDeliveryPreference.fromStorage("future-value"))
    }

    @Test
    fun `stable stored values decode to their preferences`() {
        assertEquals(STREAM_FIRST, AudiobookDeliveryPreference.fromStorage("STREAM_FIRST"))
        assertEquals(DOWNLOAD_FIRST, AudiobookDeliveryPreference.fromStorage("DOWNLOAD_FIRST"))
    }

    @Test
    fun `null book override inherits global preference`() {
        assertEquals(
            DOWNLOAD_FIRST,
            AudiobookDeliveryPreferenceResolver.resolve(DOWNLOAD_FIRST, null),
        )
    }

    @Test
    fun `stream-first book override wins over download-first global preference`() {
        assertEquals(
            STREAM_FIRST,
            AudiobookDeliveryPreferenceResolver.resolve(DOWNLOAD_FIRST, STREAM_FIRST),
        )
    }

    @Test
    fun `download-first book override wins over stream-first global preference`() {
        assertEquals(
            DOWNLOAD_FIRST,
            AudiobookDeliveryPreferenceResolver.resolve(STREAM_FIRST, DOWNLOAD_FIRST),
        )
    }
}
