package com.forgeandfable.domain.player

import com.forgeandfable.data.download.DownloadContentCandidate
import com.forgeandfable.data.download.DownloadContentSelection
import com.forgeandfable.data.download.DownloadContentSelectionPolicy
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridReadiness
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxReadiness
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.screens.detail.distinctFormatOrUnknown
import com.forgeandfable.ui.screens.detail.toRealDebridAudioParts
import com.forgeandfable.ui.screens.detail.toTorBoxDebridAudioParts
import com.forgeandfable.ui.screens.detail.upsertLibraryItem
import javax.inject.Inject
import javax.inject.Singleton

/** One look at an in-flight debrid stream preparation. No looping, no delays. */
sealed interface DebridStreamPollResult {
    /** Files resolved; [item] has been persisted with the provider file ids. */
    data class Ready(val item: LibraryItemEntity) : DebridStreamPollResult

    /** Provider is still working. [status] is its own wording, when it gave any. */
    data class Waiting(val status: String?) : DebridStreamPollResult

    /** Provider says the torrent failed. Retrying the same magnet cannot help. */
    data class Failed(val reason: String?) : DebridStreamPollResult

    /** Torrent resolved but holds nothing playable. */
    data class NoPlayableFiles(val detail: String?) : DebridStreamPollResult

    /** Several playable files, none obviously the one. */
    data class NeedsFileChoice(val torrentId: String) : DebridStreamPollResult

    /** Provider has not surfaced the torrent yet, which is normal right after submitting. */
    data object NotVisibleYet : DebridStreamPollResult
}

/**
 * Turns a submitted debrid torrent into a playable library row.
 *
 * Deliberately stateless and loop-free: the detail screen polls it for a short
 * foreground window and [com.forgeandfable.domain.download.DebridStreamPrepareWorker]
 * polls the same code in the background for as long as the provider needs. Both
 * therefore reach identical conclusions, which is what stops the foreground and
 * background paths drifting apart.
 */
@Singleton
class DebridStreamPreparer @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
) {
    suspend fun pollOnce(
        item: LibraryItemEntity,
        provider: DebridCacheProvider,
        torrentId: String,
    ): DebridStreamPollResult = when (provider) {
        DebridCacheProvider.TORBOX -> pollTorBox(item, torrentId)
        DebridCacheProvider.REAL_DEBRID -> pollRealDebrid(item, torrentId)
    }

    private suspend fun pollTorBox(
        item: LibraryItemEntity,
        torrentId: String,
    ): DebridStreamPollResult {
        val numericId = torrentId.toIntOrNull() ?: item.torBoxTorrentId
        val hash = TorBoxRepository.extractInfoHash(item.remoteUrl.orEmpty())
        val torrent = torBoxRepository.fetchRemoteItem(TorBoxSourceType.TORRENT, numericId, hash)
            .getOrNull()
            ?: return DebridStreamPollResult.NotVisibleYet

        return when (val readiness = torBoxRepository.readiness(torrent)) {
            is TorBoxReadiness.Failed -> DebridStreamPollResult.Failed(readiness.reason)
            is TorBoxReadiness.Waiting -> DebridStreamPollResult.Waiting(readiness.status.ifBlank { null })
            is TorBoxReadiness.Ready -> {
                if (readiness.files.isEmpty()) {
                    return DebridStreamPollResult.NoPlayableFiles(
                        "TorBox finished, but the torrent holds no book or audio files.",
                    )
                }
                when (
                    val selection = DownloadContentSelectionPolicy.select(
                        requestedMediaType = item.mediaType,
                        files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                        selectedFileId = item.torBoxFileId,
                    )
                ) {
                    is DownloadContentSelection.Single -> {
                        val file = readiness.files.firstOrNull { it.id == selection.fileId }
                            ?: return DebridStreamPollResult.NoPlayableFiles(
                                "TorBox no longer lists the selected file. Try another version.",
                            )
                        DebridStreamPollResult.Ready(
                            persist(
                                item.copy(
                                    torBoxTorrentId = torrent.id,
                                    torBoxFileId = file.id,
                                    mediaType = file.mediaType,
                                    format = file.format,
                                    fileSize = file.size,
                                ),
                            ),
                        )
                    }
                    is DownloadContentSelection.GroupedAudio -> {
                        val parts = readiness.files
                            .filter { it.id in selection.fileIds }
                            .toTorBoxDebridAudioParts(DebridAudioProvider.TORBOX)
                        DebridStreamPollResult.Ready(
                            persist(
                                item.copy(
                                    torBoxTorrentId = torrent.id,
                                    torBoxFileId = null,
                                    mediaType = MediaType.AUDIOBOOK,
                                    format = parts.distinctFormatOrUnknown(),
                                    fileSize = parts.sumOf { it.size },
                                    torBoxAudioParts = DebridAudioParts.encode(parts),
                                ),
                            ),
                        )
                    }
                    is DownloadContentSelection.Choose ->
                        DebridStreamPollResult.NeedsFileChoice(torrent.id.toString())
                    DownloadContentSelection.Incompatible ->
                        DebridStreamPollResult.NoPlayableFiles(
                            DownloadContentSelectionPolicy.mismatchMessage(item.mediaType),
                        )
                }
            }
        }
    }

    private suspend fun pollRealDebrid(
        item: LibraryItemEntity,
        torrentId: String,
    ): DebridStreamPollResult {
        val torrent = realDebridRepository.fetchTorrent(torrentId).getOrNull()
            ?: return DebridStreamPollResult.NotVisibleYet

        return when (val readiness = realDebridRepository.readiness(torrent)) {
            is RealDebridReadiness.Failed -> DebridStreamPollResult.Failed(readiness.reason)
            is RealDebridReadiness.Waiting -> DebridStreamPollResult.Waiting(readiness.status.ifBlank { null })
            is RealDebridReadiness.Ready -> {
                if (readiness.files.isEmpty()) {
                    return DebridStreamPollResult.NoPlayableFiles(
                        "Real-Debrid finished, but the torrent holds no book or audio files.",
                    )
                }
                when (
                    val selection = DownloadContentSelectionPolicy.select(
                        requestedMediaType = item.mediaType,
                        files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                        selectedFileId = item.realDebridFileId,
                    )
                ) {
                    is DownloadContentSelection.Single -> {
                        val file = readiness.files.firstOrNull { it.id == selection.fileId }
                            ?: return DebridStreamPollResult.NoPlayableFiles(
                                "Real-Debrid no longer lists the selected file. Try another version.",
                            )
                        DebridStreamPollResult.Ready(
                            persist(
                                item.copy(
                                    realDebridTorrentId = torrent.id,
                                    realDebridFileId = file.id,
                                    mediaType = file.mediaType,
                                    format = file.format,
                                    fileSize = file.size,
                                ),
                            ),
                        )
                    }
                    is DownloadContentSelection.GroupedAudio -> {
                        val parts = readiness.files
                            .filter { it.id in selection.fileIds }
                            .toRealDebridAudioParts(DebridAudioProvider.REAL_DEBRID)
                        DebridStreamPollResult.Ready(
                            persist(
                                item.copy(
                                    realDebridTorrentId = torrent.id,
                                    realDebridFileId = null,
                                    mediaType = MediaType.AUDIOBOOK,
                                    format = parts.distinctFormatOrUnknown(),
                                    fileSize = parts.sumOf { it.size },
                                    torBoxAudioParts = DebridAudioParts.encode(parts),
                                ),
                            ),
                        )
                    }
                    is DownloadContentSelection.Choose ->
                        DebridStreamPollResult.NeedsFileChoice(torrent.id)
                    DownloadContentSelection.Incompatible ->
                        DebridStreamPollResult.NoPlayableFiles(
                            DownloadContentSelectionPolicy.mismatchMessage(item.mediaType),
                        )
                }
            }
        }
    }

    /**
     * Writes the resolved row and clears the in-flight preparation markers.
     *
     * [DebridStreamPreparePolicy.persistedDownloadStatus] keeps `downloadStatus`
     * at NONE: the row is now streamable, and must still not read as a pending
     * device download to the download worker or to detail auto-resume.
     */
    private suspend fun persist(ready: LibraryItemEntity): LibraryItemEntity {
        check(DebridStreamPreparePolicy.shouldPersistPreparedStream(filesReady = true))
        val resolved = ready.copy(
            downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
            downloadError = null,
            streamPrepareTorrentId = null,
            streamPrepareProvider = null,
            streamPrepareStartedAt = null,
        )
        val id = upsertLibraryItem(libraryRepository, resolved)
        return resolved.copy(id = id)
    }
}
