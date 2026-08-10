package com.forgeandfable.domain.player

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Playback accepts secure remote URLs. Cleartext is only useful for local emulator/device
 * development and is restricted to loopback/private development hosts even in debug builds.
 */
object RemoteAudioUrlPolicy {
    private val localDevelopmentHosts = setOf("localhost", "127.0.0.1", "::1", "10.0.2.2")

    fun isAllowedForPlayback(value: String?, allowLocalDevelopmentHttp: Boolean): Boolean {
        val url = value?.trim()?.toHttpUrlOrNull() ?: return false
        return when (url.scheme.lowercase()) {
            "https" -> true
            "http" -> allowLocalDevelopmentHttp && url.host.lowercase() in localDevelopmentHosts
            else -> false
        }
    }
}
