package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity

sealed interface AudiobookDeliveryPlan {
    data class Stream(val source: LibraryItemEntity) : AudiobookDeliveryPlan

    data class PlayLocal(
        val urls: List<String>,
        val partDurationsMs: List<Long>,
    ) : AudiobookDeliveryPlan

    data class DownloadRequired(val source: LibraryItemEntity) : AudiobookDeliveryPlan

    data object Unavailable : AudiobookDeliveryPlan
}

/** Already validated local audio, with multipart order and durations kept parallel. */
data class AudiobookLocalMedia(
    val urls: List<String>,
    val partDurationsMs: List<Long>,
)

/** Supplied only after the selected source has been validated as streamable. */
sealed interface AudiobookRemoteStreamCapability {
    data object Available : AudiobookRemoteStreamCapability
    data object Unavailable : AudiobookRemoteStreamCapability
}

object AudiobookDeliveryPlanner {
    fun plan(
        source: LibraryItemEntity,
        preference: AudiobookDeliveryPreference,
        localMedia: AudiobookLocalMedia?,
        remoteStream: AudiobookRemoteStreamCapability,
    ): AudiobookDeliveryPlan = when (preference) {
        // A complete local copy wins under either preference; the preference
        // only decides what happens when there is none.
        AudiobookDeliveryPreference.STREAM_FIRST -> localMedia?.toPlan() ?: when (remoteStream) {
            AudiobookRemoteStreamCapability.Available -> AudiobookDeliveryPlan.Stream(source)
            AudiobookRemoteStreamCapability.Unavailable -> AudiobookDeliveryPlan.Unavailable
        }
        AudiobookDeliveryPreference.DOWNLOAD_FIRST ->
            localMedia?.toPlan() ?: AudiobookDeliveryPlan.DownloadRequired(source)
    }

    private fun AudiobookLocalMedia.toPlan(): AudiobookDeliveryPlan.PlayLocal? {
        if (urls.isEmpty() || urls.any(String::isBlank)) return null
        if (partDurationsMs.isNotEmpty() && partDurationsMs.size != urls.size) return null

        return AudiobookDeliveryPlan.PlayLocal(urls, partDurationsMs)
    }
}
