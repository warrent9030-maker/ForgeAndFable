package com.forgeandfable.domain.model

object RealDebridSourceIdentity {
    fun torrentSourceId(torrentId: String): String = "realdebrid:torrent:$torrentId"

    fun fileSourceId(torrentId: String, fileId: Int): String =
        "realdebrid:torrent:$torrentId:file:$fileId"

    fun isRealDebridSourceId(sourceId: String): Boolean =
        sourceId.startsWith("realdebrid:torrent:", ignoreCase = true)
}
