package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Test

class AudiobookStreamFailureMessagesTest {
    @Test
    fun providerUnavailableNamesTheProviderAndPointsAtSettings() {
        assertEquals(
            "TorBox is unavailable. Check its settings and try again.",
            AudiobookStreamResult.ProviderUnavailable("TorBox").toUserMessage(),
        )
        assertEquals(
            "Real-Debrid is unavailable. Check its settings and try again.",
            AudiobookStreamResult.ProviderUnavailable("Real-Debrid").toUserMessage(),
        )
    }

    @Test
    fun torrentWithoutAConfiguredProviderAsksToEnableOne() {
        assertEquals(
            "Enable TorBox or Real-Debrid in Settings, then try Stream again.",
            TORRENT_SOURCE_NEEDS_DOWNLOAD,
        )
    }
}
