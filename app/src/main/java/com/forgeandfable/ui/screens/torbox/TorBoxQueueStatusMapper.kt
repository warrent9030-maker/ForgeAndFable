package com.forgeandfable.ui.screens.torbox

import com.forgeandfable.data.remote.model.TorBoxQueuedTorrent
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.data.repository.TorBoxQueuedRemoteItem
import com.forgeandfable.data.repository.TorBoxRemoteItem
import com.forgeandfable.data.repository.TorBoxSourceType

enum class TorBoxLifecycleState(
    val title: String,
    val summary: String,
) {
    SUBMITTED_QUEUED("Submitted / queued", "Waiting for TorBox to start work"),
    PROCESSING_DOWNLOADING("Processing / downloading", "TorBox is fetching or preparing files"),
    CACHED_READY("Cached / ready", "Files are available to request or download"),
    COMPLETED("Completed", "TorBox processing has completed"),
    FAILED_ERROR("Failed / error", "TorBox reported a problem"),
}

data class TorBoxQueueStatusItem(
    val id: String,
    val sourceType: TorBoxSourceType,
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
    ): List<TorBoxQueueStatusItem> =
        mapRemote(
            downloads = downloads.map { torrent -> TorBoxRemoteItem(TorBoxSourceType.TORRENT, torrent) },
            queued = queued.map { item -> TorBoxQueuedRemoteItem(TorBoxSourceType.TORRENT, item) },
        )

    fun mapRemote(
        downloads: List<TorBoxRemoteItem>,
        queued: List<TorBoxQueuedRemoteItem>,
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

    fun mapDownload(
        torrent: TorBoxTorrent,
        sourceType: TorBoxSourceType = TorBoxSourceType.TORRENT,
    ): TorBoxQueueStatusItem =
        mapDownload(TorBoxRemoteItem(sourceType, torrent))

    fun mapDownload(remoteItem: TorBoxRemoteItem): TorBoxQueueStatusItem {
        val torrent = remoteItem.item
        val sourceType = remoteItem.sourceType
        return TorBoxQueueStatusItem(
            id = sourceType.sourceId(torrent.id),
            sourceType = sourceType,
            name = torrent.name.ifBlank { "TorBox ${sourceType.label} #${torrent.id}" },
            hash = torrent.hash,
            lifecycleState = downloadState(torrent),
            rawStatus = torrent.status,
            sizeBytes = torrent.size,
            createdAt = torrent.createdAt,
            updatedAt = torrent.updatedAt,
            fileCount = torrent.files.orEmpty().size,
        )
    }

    fun mapQueued(
        item: TorBoxQueuedTorrent,
        sourceType: TorBoxSourceType = TorBoxSourceType.TORRENT,
    ): TorBoxQueueStatusItem =
        mapQueued(TorBoxQueuedRemoteItem(sourceType, item))

    fun mapQueued(remoteItem: TorBoxQueuedRemoteItem): TorBoxQueueStatusItem {
        val item = remoteItem.item
        val sourceType = remoteItem.sourceType
        return TorBoxQueueStatusItem(
            id = item.id?.let(sourceType::sourceId)
                ?: sourceType.scopedKey(item.hash ?: item.magnet ?: item.name ?: "queued"),
            sourceType = sourceType,
            name = item.name?.takeIf { it.isNotBlank() } ?: "Queued TorBox ${sourceType.label}",
            hash = item.hash,
            lifecycleState = queuedState(item.status),
            rawStatus = item.status,
            sizeBytes = null,
            createdAt = item.createdAt,
            updatedAt = null,
            fileCount = 0,
        )
    }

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

    private fun TorBoxRemoteItem.keys(): List<String> =
        item.keys().map { key -> sourceType.scopedKey(key) }

    private fun TorBoxQueuedRemoteItem.keys(): List<String> =
        item.keys().map { key -> sourceType.scopedKey(key) }

    private fun TorBoxTorrent.keys(): List<String> =
        listOfNotNull(id.toString(), hash?.lowercase(), magnet?.lowercase())

    private fun TorBoxQueuedTorrent.keys(): List<String> =
        listOfNotNull(id?.toString(), hash?.lowercase(), magnet?.lowercase())

    private fun TorBoxSourceType.scopedKey(value: String): String =
        "${queueType}:${value.lowercase()}"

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
