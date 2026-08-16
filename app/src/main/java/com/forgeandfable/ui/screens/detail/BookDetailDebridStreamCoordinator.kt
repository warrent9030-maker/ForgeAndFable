package com.forgeandfable.ui.screens.detail

import android.content.Context
import androidx.work.WorkManager
import com.forgeandfable.data.download.DownloadContentCandidate
import com.forgeandfable.data.download.DownloadContentSelection
import com.forgeandfable.data.download.DownloadContentSelectionPolicy
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridReadiness
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxReadiness
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.RealDebridSourceIdentity
import com.forgeandfable.domain.player.CachedDebridStreamPolicy
import com.forgeandfable.domain.player.DEBRID_STREAM_STILL_PREPARING
import com.forgeandfable.domain.player.DebridCacheHints
import com.forgeandfable.domain.player.DebridCacheProvider
import com.forgeandfable.domain.player.DebridStreamPreparePolicy
import com.forgeandfable.domain.player.TORRENT_SOURCE_NEEDS_DOWNLOAD
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Prepares a debrid-backed stream on the book detail screen: resolving which
 * provider can serve a magnet, submitting it when needed, polling until the
 * audio is ready, and clearing the persisted READY status so the download
 * worker never treats a stream as a pending device download.
 */
internal class BookDetailDebridStreamCoordinator(
    private val uiState: MutableStateFlow<BookDetailUiState>,
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
    private val tokenProvider: TokenProvider,
    private val appContext: Context,
) {
    /**
     * Stream must not leave/keep READY, or detail auto-resume and the download
     * worker will treat the title as a pending device download.
     */
    suspend fun clearReadyStatusForStream(item: LibraryItemEntity): LibraryItemEntity {
        if (!DebridStreamPreparePolicy.shouldClearReadyForStream(item.downloadStatus, item.localFilePath)) {
            return item
        }
        val cleared = item.copy(
            downloadStatus = DownloadStatus.NONE,
            downloadError = null,
        )
        if (item.id > 0L) {
            libraryRepository.update(cleared)
            WorkManager.getInstance(appContext)
                .cancelUniqueWork(DebridDownloadRetryWorker.workName(item.id))
        }
        markMatchingSource(uiState, cleared)
        uiState.value = uiState.value.copy(
            item = uiState.value.item?.mergeDownloadState(cleared),
        )
        return cleared
    }

    suspend fun prepareMagnetForDebridStream(source: LibraryItemEntity): LibraryItemEntity? {
        val state = uiState.value
        if (!DownloadSourcePolicy.isMagnetUrl(source.remoteUrl)) return null
        val hash = TorBoxRepository.extractInfoHash(source.remoteUrl.orEmpty())
        val liveTorBoxCached = if (state.torBoxEnabled && !hash.isNullOrBlank()) {
            torBoxRepository.checkCached(hash).getOrNull()
        } else {
            null
        }
        val provider = CachedDebridStreamPolicy.resolveProvider(
            source = source,
            torBoxEnabled = state.torBoxEnabled,
            realDebridEnabled = state.realDebridEnabled,
            torBoxLiveCached = liveTorBoxCached,
        ) ?: return null

        val hints = DebridCacheHints.fromDescription(source.description)
            .let { base ->
                when (liveTorBoxCached) {
                    true -> base.copy(torBox = true)
                    false -> base.copy(torBox = false)
                    null -> base
                }
            }
        val knownCached = hints.preferredProvider(state.torBoxEnabled, state.realDebridEnabled) != null ||
            liveTorBoxCached == true

        uiState.value = uiState.value.copy(
            sourceActionMessage = when (provider) {
                DebridCacheProvider.TORBOX ->
                    if (knownCached) "Preparing TorBox cached stream..."
                    else "Adding to TorBox for streaming..."
                DebridCacheProvider.REAL_DEBRID ->
                    if (knownCached) "Preparing Real-Debrid cached stream..."
                    else "Adding to Real-Debrid for streaming..."
            },
            sourceActionError = null,
        )

        return when (provider) {
            DebridCacheProvider.TORBOX -> prepareTorBoxStream(source, allowLongWait = !knownCached)
            DebridCacheProvider.REAL_DEBRID -> prepareRealDebridStream(source, allowLongWait = !knownCached)
        }
    }

    fun debridStreamFailureMessage(source: LibraryItemEntity): String {
        val state = uiState.value
        return when {
            !state.torBoxEnabled && !state.realDebridEnabled -> TORRENT_SOURCE_NEEDS_DOWNLOAD
            source.torBoxTorrentId != null || !source.realDebridTorrentId.isNullOrBlank() ->
                DEBRID_STREAM_STILL_PREPARING
            else -> DEBRID_STREAM_STILL_PREPARING
        }
    }

    private suspend fun prepareTorBoxStream(
        source: LibraryItemEntity,
        allowLongWait: Boolean,
    ): LibraryItemEntity? {
        val remote = source.remoteUrl.orEmpty()
        if (tokenProvider.getToken().isNullOrBlank()) return null
        val preparedItem = prepareLibraryItem(uiState, libraryRepository, audibleRepository, source, remote)
        val createResult = submitTorBoxTorrent(uiState, torBoxRepository, remote) ?: return null
        val torrentId = createResult.torrentId ?: return null
        var current = preparedItem.copy(
            source = ContentSource.TORBOX,
            sourceId = TorBoxSourceType.TORRENT.sourceId(torrentId),
            torBoxTorrentId = torrentId,
            downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
            downloadError = null,
        )
        val newId = upsertLibraryItem(libraryRepository, current)
        current = current.copy(id = newId)
        markMatchingSource(uiState, current)

        val attempts = if (allowLongWait) TORBOX_STREAM_POLL_ATTEMPTS else TORBOX_POLL_ATTEMPTS
        repeat(attempts) { attempt ->
            val torrentResult = torBoxRepository.fetchRemoteItem(
                TorBoxSourceType.TORRENT,
                current.torBoxTorrentId,
                createResult.hash,
            )
            val torrent = torrentResult.getOrNull()
            if (torrent != null) {
                when (val readiness = torBoxRepository.readiness(torrent)) {
                    is TorBoxReadiness.Failed -> return null
                    is TorBoxReadiness.Waiting -> {
                        uiState.value = uiState.value.copy(
                            sourceActionMessage = readiness.status.ifBlank {
                                "Waiting for TorBox to finish preparing..."
                            },
                        )
                    }
                    is TorBoxReadiness.Ready -> {
                        if (readiness.files.isEmpty()) return null
                        return when (
                            val selection = DownloadContentSelectionPolicy.select(
                                requestedMediaType = current.mediaType,
                                files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                                selectedFileId = current.torBoxFileId,
                            )
                        ) {
                            is DownloadContentSelection.Single -> {
                                val file = readiness.files.firstOrNull { it.id == selection.fileId } ?: return null
                                val ready = current.copy(
                                    torBoxTorrentId = torrent.id,
                                    torBoxFileId = file.id,
                                    mediaType = file.mediaType,
                                    format = file.format,
                                    fileSize = file.size,
                                    downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
                                    downloadError = null,
                                )
                                libraryRepository.update(ready)
                                markMatchingSource(uiState, ready)
                                ready
                            }
                            is DownloadContentSelection.GroupedAudio -> {
                                val files = readiness.files.filter { it.id in selection.fileIds }
                                val parts = files.toTorBoxDebridAudioParts(DebridAudioProvider.TORBOX)
                                val ready = current.copy(
                                    torBoxTorrentId = torrent.id,
                                    torBoxFileId = null,
                                    mediaType = MediaType.AUDIOBOOK,
                                    format = parts.distinctFormatOrUnknown(),
                                    fileSize = parts.sumOf { it.size },
                                    torBoxAudioParts = DebridAudioParts.encode(parts),
                                    downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
                                    downloadError = null,
                                )
                                libraryRepository.update(ready)
                                markMatchingSource(uiState, ready)
                                ready
                            }
                            is DownloadContentSelection.Choose,
                            DownloadContentSelection.Incompatible -> null
                        }
                    }
                }
            } else {
                uiState.value = uiState.value.copy(
                    sourceActionMessage = "Waiting for TorBox to accept the torrent...",
                )
            }
            if (attempt < attempts - 1) delay(TORBOX_POLL_DELAY_MS)
        }
        return null
    }

    private suspend fun prepareRealDebridStream(
        source: LibraryItemEntity,
        allowLongWait: Boolean,
    ): LibraryItemEntity? {
        val remote = source.remoteUrl.orEmpty()
        if (tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).isNullOrBlank()) return null
        val preparedItem = prepareRealDebridLibraryItem(uiState, libraryRepository, audibleRepository, source, remote)
        val createResult = submitRealDebridMagnet(uiState, realDebridRepository, remote) ?: return null
        var current = preparedItem.copy(
            source = ContentSource.REAL_DEBRID,
            sourceId = RealDebridSourceIdentity.torrentSourceId(createResult.torrentId),
            realDebridTorrentId = createResult.torrentId,
            downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
            downloadError = null,
        )
        val newId = upsertLibraryItem(libraryRepository, current)
        current = current.copy(id = newId)
        markMatchingSource(uiState, current)

        val attempts = if (allowLongWait) REAL_DEBRID_STREAM_POLL_ATTEMPTS else REAL_DEBRID_POLL_ATTEMPTS
        repeat(attempts) { attempt ->
            val torrentResult = realDebridRepository.fetchTorrent(createResult.torrentId)
            val torrent = torrentResult.getOrNull() ?: run {
                uiState.value = uiState.value.copy(
                    sourceActionMessage = "Waiting for Real-Debrid to accept the torrent...",
                )
                if (attempt < attempts - 1) delay(REAL_DEBRID_POLL_DELAY_MS)
                return@repeat
            }
            when (val readiness = realDebridRepository.readiness(torrent)) {
                is RealDebridReadiness.Failed -> return null
                is RealDebridReadiness.Waiting -> {
                    uiState.value = uiState.value.copy(
                        sourceActionMessage = readiness.status.ifBlank {
                            "Waiting for Real-Debrid to finish preparing..."
                        },
                    )
                }
                is RealDebridReadiness.Ready -> {
                    if (readiness.files.isEmpty()) return null
                    return when (
                        val selection = DownloadContentSelectionPolicy.select(
                            requestedMediaType = current.mediaType,
                            files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                            selectedFileId = current.realDebridFileId,
                        )
                    ) {
                        is DownloadContentSelection.Single -> {
                            val file = readiness.files.firstOrNull { it.id == selection.fileId } ?: return null
                            val ready = current.copy(
                                realDebridTorrentId = torrent.id,
                                realDebridFileId = file.id,
                                mediaType = file.mediaType,
                                format = file.format,
                                fileSize = file.size,
                                downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
                                downloadError = null,
                            )
                            libraryRepository.update(ready)
                            markMatchingSource(uiState, ready)
                            ready
                        }
                        is DownloadContentSelection.GroupedAudio -> {
                            val files = readiness.files.filter { it.id in selection.fileIds }
                            val parts = files.toRealDebridAudioParts(DebridAudioProvider.REAL_DEBRID)
                            val ready = current.copy(
                                realDebridTorrentId = torrent.id,
                                realDebridFileId = null,
                                mediaType = MediaType.AUDIOBOOK,
                                format = parts.distinctFormatOrUnknown(),
                                fileSize = parts.sumOf { it.size },
                                torBoxAudioParts = DebridAudioParts.encode(parts),
                                downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
                                downloadError = null,
                            )
                            libraryRepository.update(ready)
                            markMatchingSource(uiState, ready)
                            ready
                        }
                        is DownloadContentSelection.Choose,
                        DownloadContentSelection.Incompatible -> null
                    }
                }
            }
            if (attempt < attempts - 1) delay(REAL_DEBRID_POLL_DELAY_MS)
        }
        return null
    }

    private companion object {
        const val TORBOX_STREAM_POLL_ATTEMPTS = 60
        const val REAL_DEBRID_STREAM_POLL_ATTEMPTS = 36
    }
}
