package com.forgeandfable.ui.screens.realdebrid

import com.forgeandfable.data.remote.model.RealDebridTorrent
import com.forgeandfable.data.repository.RealDebridRepository

enum class RealDebridLifecycleState(
    val title: String,
    val summary: String,
) {
    SUBMITTED_QUEUED("Submitted / queued", "Waiting for Real-Debrid to start work"),
    PROCESSING_DOWNLOADING("Processing / downloading", "Real-Debrid is fetching or preparing files"),
    CACHED_READY("Cached / ready", "Files are available to request or download"),
    COMPLETED("Completed", "Real-Debrid processing has completed"),
    FAILED_ERROR("Failed / error", "Real-Debrid reported a problem"),
}

data class RealDebridQueueStatusItem(
    val id: String,
    val name: String,
    val hash: String?,
    val lifecycleState: RealDebridLifecycleState,
    val rawStatus: String?,
    val sizeBytes: Long?,
    val fileCount: Int,
    val hasLinks: Boolean,
)

object RealDebridQueueStatusMapper {

    fun map(torrents: List<RealDebridTorrent>): List<RealDebridQueueStatusItem> =
        torrents.map(::mapTorrent)
            .sortedWith(
                compareBy<RealDebridQueueStatusItem> { it.lifecycleState.sortOrder }
                    .thenByDescending { it.sizeBytes ?: 0L },
            )

    fun mapTorrent(torrent: RealDebridTorrent): RealDebridQueueStatusItem =
        RealDebridQueueStatusItem(
            id = torrent.id,
            name = torrent.filename?.takeIf { it.isNotBlank() } ?: "Real-Debrid torrent #${torrent.id}",
            hash = torrent.hash,
            lifecycleState = lifecycleState(torrent),
            rawStatus = torrent.status,
            sizeBytes = torrent.bytes,
            fileCount = torrent.files.size,
            hasLinks = torrent.links.isNotEmpty(),
        )

    private fun lifecycleState(torrent: RealDebridTorrent): RealDebridLifecycleState {
        val status = torrent.status.orEmpty()
        return when {
            status.hasAny("error", "magnet_error", "dead", "virus") -> RealDebridLifecycleState.FAILED_ERROR
            status.hasAny("downloaded") && torrent.links.isNotEmpty() -> RealDebridLifecycleState.COMPLETED
            torrent.links.isNotEmpty() -> RealDebridLifecycleState.CACHED_READY
            status.hasAny("downloading", "compressing", "uploading") -> RealDebridLifecycleState.PROCESSING_DOWNLOADING
            status.hasAny("magnet_conversion", "waiting_for_files") -> RealDebridLifecycleState.PROCESSING_DOWNLOADING
            status.hasAny("queued") -> RealDebridLifecycleState.SUBMITTED_QUEUED
            else -> RealDebridLifecycleState.SUBMITTED_QUEUED
        }
    }

    private fun String.hasAny(vararg needles: String): Boolean =
        needles.any { contains(it, ignoreCase = true) }

    private val RealDebridLifecycleState.sortOrder: Int
        get() = when (this) {
            RealDebridLifecycleState.FAILED_ERROR -> 0
            RealDebridLifecycleState.PROCESSING_DOWNLOADING -> 1
            RealDebridLifecycleState.SUBMITTED_QUEUED -> 2
            RealDebridLifecycleState.CACHED_READY -> 3
            RealDebridLifecycleState.COMPLETED -> 4
        }
}
