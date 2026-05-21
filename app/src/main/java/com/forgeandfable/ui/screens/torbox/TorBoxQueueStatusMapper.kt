package com.forgeandfable.ui.screens.torbox

import com.forgeandfable.data.remote.model.TorBoxQueuedTorrent
import com.forgeandfable.data.remote.model.TorBoxTorrent

enum class TorBoxLifecycleState(
    val title: String,
    val summary: String,
) {
    SUBMITTED_QUEUED("Submitted / queued", "Waiting for TorBox to start work"),
    PROCESSING_DOWNLOADING("Processing / downloading", "TorBox is fetching or preparing files"),
    CACHED_READY("Cached / ready", "Files are available to request or download"),
    COMPLETED("Completed", "Torrent processing has completed"),
    FAILED_ERROR("Failed / error", "TorBox reported a problem"),
}

data class TorBoxQueueStatusItem(
    val id: String,
    val name: String,
    val hash: String?,
    val lifecycleState: TorBoxLifecycleState,
    val rawStatus: String?,
    val sizeBytes: Long?,
    val createdAt: String?,
    val updatedAt: String?,
    val fileCount: Int,
)

object TorBoxQueueStatusMapper {
    fun map(
        downloads: List<TorBoxTorrent>,
        queued: List<TorBoxQueuedTorrent>,
    ): List<TorBoxQueueStatusItem> {
        val downloadKeys = downloads.flatMap { torrent -> torrent.keys() }.toSet()
        val queuedItems = queued
            .filterNot { item -> item.keys().any(downloadKeys::contains) }
            .map(::mapQueued)

        return (queuedItems + downloads.map(::mapDownload))
            .sortedWith(
                compareBy<TorBoxQueueStatusItem> { it.lifecycleState.sortOrder }
                    .thenByDescending { it.updatedAt ?: it.createdAt ?: "" },
            )
    }

    fun mapDownload(torrent: TorBoxTorrent): TorBoxQueueStatusItem =
        TorBoxQueueStatusItem(
            id = torrent.id.toString(),
            name = torrent.name.ifBlank { "TorBox torrent #${torrent.id}" },
            hash = torrent.hash,
            lifecycleState = downloadState(torrent),
            rawStatus = torrent.status,
            sizeBytes = torrent.size,
            createdAt = torrent.createdAt,
            updatedAt = torrent.updatedAt,
            fileCount = torrent.files.orEmpty().size,
        )

    fun mapQueued(item: TorBoxQueuedTorrent): TorBoxQueueStatusItem =
        TorBoxQueueStatusItem(
            id = item.id?.toString() ?: item.hash ?: item.magnet ?: item.name ?: "queued",
            name = item.name?.takeIf { it.isNotBlank() } ?: "Queued TorBox torrent",
            hash = item.hash,
            lifecycleState = queuedState(item.status),
            rawStatus = item.status,
            sizeBytes = null,
            createdAt = item.createdAt,
            updatedAt = null,
            fileCount = 0,
        )

    private fun downloadState(torrent: TorBoxTorrent): TorBoxLifecycleState {
        val status = torrent.status.orEmpty()
        return when {
            status.hasAny("error", "failed", "failure", "dead") -> TorBoxLifecycleState.FAILED_ERROR
            status.hasAny("complete", "completed", "finished") -> TorBoxLifecycleState.COMPLETED
            torrent.downloadPresent == true ||
                !torrent.downloadUrl.isNullOrBlank() ||
                torrent.files.orEmpty().any { !it.downloadUrl.isNullOrBlank() } ->
                TorBoxLifecycleState.CACHED_READY
            status.hasAny("cached", "ready", "available") -> TorBoxLifecycleState.CACHED_READY
            status.hasAny("download", "downloading", "process", "processing", "active") ->
                TorBoxLifecycleState.PROCESSING_DOWNLOADING
            else -> TorBoxLifecycleState.PROCESSING_DOWNLOADING
        }
    }

    private fun queuedState(status: String?): TorBoxLifecycleState {
        val value = status.orEmpty()
        return when {
            value.hasAny("error", "failed", "failure", "dead") -> TorBoxLifecycleState.FAILED_ERROR
            value.hasAny("download", "downloading", "process", "processing", "active") ->
                TorBoxLifecycleState.PROCESSING_DOWNLOADING
            else -> TorBoxLifecycleState.SUBMITTED_QUEUED
        }
    }

    private fun TorBoxTorrent.keys(): List<String> =
        listOfNotNull(id.toString(), hash?.lowercase(), magnet?.lowercase())

    private fun TorBoxQueuedTorrent.keys(): List<String> =
        listOfNotNull(id?.toString(), hash?.lowercase(), magnet?.lowercase())

    private fun String.hasAny(vararg needles: String): Boolean =
        needles.any { contains(it, ignoreCase = true) }

    private val TorBoxLifecycleState.sortOrder: Int
        get() = when (this) {
            TorBoxLifecycleState.FAILED_ERROR -> 0
            TorBoxLifecycleState.PROCESSING_DOWNLOADING -> 1
            TorBoxLifecycleState.SUBMITTED_QUEUED -> 2
            TorBoxLifecycleState.CACHED_READY -> 3
            TorBoxLifecycleState.COMPLETED -> 4
        }
}
