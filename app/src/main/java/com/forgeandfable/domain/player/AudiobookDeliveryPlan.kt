package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import java.io.File

sealed interface AudiobookDeliveryPlan {
    data class Stream(val source: LibraryItemEntity) : AudiobookDeliveryPlan

    data class PlayLocal(
        val urls: List<String>,
        val partDurationsMs: List<Long>,
    ) : AudiobookDeliveryPlan

    data class DownloadRequired(val source: LibraryItemEntity) : AudiobookDeliveryPlan

    data object Unavailable : AudiobookDeliveryPlan
}

object AudiobookDeliveryPlanner {
    fun plan(
        source: LibraryItemEntity,
        preference: AudiobookDeliveryPreference,
        localPathExists: (String) -> Boolean = { File(it).isFile },
    ): AudiobookDeliveryPlan {
        val localMedia = AudiobookLocalMediaExtractor.extract(source, localPathExists)
        return when (preference) {
            AudiobookDeliveryPreference.STREAM_FIRST -> when {
                source.hasDurableRemoteIdentity() -> AudiobookDeliveryPlan.Stream(source)
                localMedia != null -> localMedia
                else -> AudiobookDeliveryPlan.Unavailable
            }

            AudiobookDeliveryPreference.DOWNLOAD_FIRST ->
                localMedia ?: AudiobookDeliveryPlan.DownloadRequired(source)
        }
    }
}

internal object AudiobookLocalMediaExtractor {
    fun extract(
        source: LibraryItemEntity,
        localPathExists: (String) -> Boolean,
    ): AudiobookDeliveryPlan.PlayLocal? {
        val partPaths = DebridAudioParts.decodeLocalPaths(source.localPartPaths)
        if (partPaths.isNotEmpty() && partPaths.all(localPathExists)) {
            val durations = DebridAudioParts.decodeLocalDurations(source.localPartDurationsMs)
                .takeIf { it.size == partPaths.size }
                .orEmpty()
            return AudiobookDeliveryPlan.PlayLocal(partPaths, durations)
        }

        val localPath = source.localFilePath
            ?.takeIf { it.isNotBlank() && localPathExists(it) }
            ?: return null
        return AudiobookDeliveryPlan.PlayLocal(listOf(localPath), emptyList())
    }
}

private fun LibraryItemEntity.hasDurableRemoteIdentity(): Boolean =
    !remoteUrl.isNullOrBlank() ||
        (torBoxTorrentId != null && torBoxFileId != null) ||
        (!realDebridTorrentId.isNullOrBlank() && realDebridFileId != null) ||
        DebridAudioParts.decode(torBoxAudioParts).isNotEmpty()
