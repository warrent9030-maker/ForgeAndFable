package com.forgeandfable.domain.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteAudioUrlPolicyTest {
    @Test
    fun httpsIsAllowedForRemotePlayback() {
        assertTrue(RemoteAudioUrlPolicy.isAllowedForPlayback("https://audio.example/book", false))
    }

    @Test
    fun externalHttpIsRejectedEvenWhenLocalDevelopmentIsEnabled() {
        assertFalse(RemoteAudioUrlPolicy.isAllowedForPlayback("http://audio.example/book", true))
    }

    @Test
    fun localhostHttpIsOnlyAllowedForDebugDevelopment() {
        assertTrue(RemoteAudioUrlPolicy.isAllowedForPlayback("http://127.0.0.1:8080/book", true))
        assertTrue(RemoteAudioUrlPolicy.isAllowedForPlayback("http://10.0.2.2:8080/book", true))
        assertFalse(RemoteAudioUrlPolicy.isAllowedForPlayback("http://127.0.0.1:8080/book", false))
    }

    @Test
    fun nonHttpSchemesAreRejected() {
        assertFalse(RemoteAudioUrlPolicy.isAllowedForPlayback("magnet:?xt=urn:btih:test", true))
        assertFalse(RemoteAudioUrlPolicy.isAllowedForPlayback("not-a-url", true))
    }
}
