package com.forgeandfable.data.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.TorBoxSourceType
import java.util.Locale

/** Stable private transfer identity. It deliberately contains no URL, token, or filename. */
object TransferIdentityPolicy {
    fun forItem(item: LibraryItemEntity, provider: String, fileId: Int, sourceType: String? = null): String {
        val normalizedProvider = provider.uppercase(Locale.ROOT)
        val providerId = if (normalizedProvider == "TORBOX") item.torBoxTorrentId?.toString().orEmpty()
            else item.realDebridTorrentId.orEmpty()
        val type = if (normalizedProvider == "TORBOX") sourceType ?: TorBoxSourceType.fromSourceId(item.sourceId).name else ""
        return "library:${item.id}|source:${item.source.name}|provider:$normalizedProvider|sourceType:$type|torrent:$providerId|file:$fileId"
    }

    fun forItem(item: LibraryItemEntity): Set<String> = buildSet {
        add(forItem(item, "TORBOX", item.torBoxFileId ?: 0))
        add(forItem(item, "REAL_DEBRID", item.realDebridFileId ?: 0))
        add(forItem(item, "REAL_DEBRID_DIRECT", 0))
        DebridAudioParts.decode(item.torBoxAudioParts).forEach { part ->
            add(forItem(item, part.provider.name, part.id))
        }
    }
}
