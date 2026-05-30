package com.forgeandfable.domain.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object TorBoxSourceIdentity {
    fun isClearlyTorBoxBacked(vararg values: String?): Boolean =
        values.any { value ->
            value?.contains("torbox", ignoreCase = true) == true
        }

    fun hasTorBoxSourceId(sourceId: String): Boolean =
        sourceId.startsWith("torbox:", ignoreCase = true)

    fun isTorBoxDirectUrl(remoteUrl: String?): Boolean {
        val host = remoteUrl
            ?.trim()
            ?.toHttpUrlOrNull()
            ?.host
            ?.lowercase()
            ?: return false
        return host == "torbox.app" || host.endsWith(".torbox.app")
    }
}
