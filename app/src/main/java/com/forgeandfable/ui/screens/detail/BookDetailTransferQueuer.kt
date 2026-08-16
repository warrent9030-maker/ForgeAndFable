package com.forgeandfable.ui.screens.detail

import android.content.Context
import com.forgeandfable.data.download.AutoDownloadPolicy
import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.data.download.DownloadNetworkPolicy
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridDownloadableFile
import com.forgeandfable.data.repository.TorBoxAudioPart
import com.forgeandfable.data.repository.TorBoxAudioParts
import com.forgeandfable.data.repository.TorBoxDownloadableFile
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.download.DownloadProgressDisplay
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.LibrarySynopsisPolicy
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Executes a device transfer on the book detail screen once the debrid source
 * is ready: choosing the file, queueing it with the download worker, mirroring
 * progress back onto the UI state, and driving failures into the auto-retry
 * budget. Polling provider readiness lives in `BookDetailDownloadCoordinator`,
 * which hands off here the moment there is something to download.
 */
internal class BookDetailTransferQueuer(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<BookDetailUiState>,
    private val libraryRepository: LibraryRepository,
    private val tokenProvider: TokenProvider,
    private val userSettingsDao: UserSettingsDao,
    private val downloadNetworkPolicy: DownloadNetworkPolicy,
    private val appContext: Context,
) {
    /** Held so a re-load doesn't stack a second collector on the same row. */
    private var downloadStateJob: Job? = null

    /** Mirror the transfer worker's durable download state onto this screen. */
    fun observeDownloadState(itemId: Long) {
        downloadStateJob?.cancel()
        downloadStateJob = scope.launch {
            libraryRepository.observeById(itemId)
                .filterNotNull()
                .distinctUntilChanged { old, new ->
                    old.downloadStatus == new.downloadStatus &&
                        old.downloadProgress == new.downloadProgress &&
                        old.downloadError == new.downloadError &&
                        old.localFilePath == new.localFilePath &&
                        old.localPartPaths == new.localPartPaths
                }
                .collect { stored ->
                    uiState.update { state ->
                        val current = state.item ?: return@update state
                        state.copy(
                            item = current.mergeDownloadState(stored),
                            downloadProgress = activeDownloadProgress(stored),
                        )
                    }
                }
        }
    }

    suspend fun downloadDirectTorBoxSource(item: LibraryItemEntity) {
        queueTransfer(prepareDirectTorBoxItem(item))
    }

    suspend fun downloadGroupedTorBoxAudioParts(
        savedItem: LibraryItemEntity,
        parts: List<TorBoxAudioPart>,
        token: String,
        sourceType: TorBoxSourceType,
    ) {
        queueTransfer(savedItem.copy(torBoxAudioParts = TorBoxAudioParts.encode(parts)))
    }

    suspend fun downloadGroupedRealDebridAudioParts(
        savedItem: LibraryItemEntity,
        torrentId: String,
        files: List<RealDebridDownloadableFile>,
    ) {
        queueTransfer(savedItem.copy(
            realDebridTorrentId = torrentId,
            realDebridFileId = null,
            torBoxAudioParts = DebridAudioParts.encode(files.toRealDebridAudioParts(DebridAudioProvider.REAL_DEBRID)),
        ))
    }

    suspend fun downloadDirectRealDebridLink(item: LibraryItemEntity, remote: String) {
        queueTransfer(item.copy(remoteUrl = remote))
    }

    suspend fun downloadTorBoxFile(
        item: LibraryItemEntity,
        torrentId: Int,
        file: TorBoxDownloadableFile,
        sourceType: TorBoxSourceType = TorBoxSourceType.fromSourceId(item.sourceId),
    ) {
        queueTransfer(item.copy(
            torBoxTorrentId = torrentId,
            torBoxFileId = file.id,
            mediaType = file.mediaType,
            format = file.format,
            fileSize = file.size,
        ))
    }

    suspend fun downloadRealDebridFile(
        item: LibraryItemEntity,
        torrentId: String,
        file: RealDebridDownloadableFile,
    ) {
        queueTransfer(item.copy(
            realDebridTorrentId = torrentId,
            realDebridFileId = file.id,
            mediaType = file.mediaType,
            format = file.format,
            fileSize = file.size,
        ))
    }

    suspend fun maybeDownloadTorBoxFile(
        item: LibraryItemEntity,
        torrentId: Int,
        file: TorBoxDownloadableFile,
        manual: Boolean,
        sourceType: TorBoxSourceType = TorBoxSourceType.fromSourceId(item.sourceId),
    ) {
        if (!manual && !canAutoDownload()) {
            val ready = item.copy(
                torBoxTorrentId = torrentId,
                torBoxFileId = file.id,
                mediaType = file.mediaType,
                format = file.format,
                fileSize = file.size,
                downloadStatus = DownloadStatus.READY,
                downloadError = null,
            )
            libraryRepository.update(ready)
            markMatchingSource(uiState, ready)
            uiState.value = uiState.value.copy(
                item = uiState.value.item?.mergeDownloadState(ready),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = readyToDownloadMessage("TorBox"),
                sourceActionError = null,
            )
            return
        }

        downloadTorBoxFile(item, torrentId, file, sourceType)
    }

    suspend fun maybeDownloadGroupedTorBoxAudioParts(
        item: LibraryItemEntity,
        torrentId: Int,
        files: List<TorBoxDownloadableFile>,
        manual: Boolean,
        sourceType: TorBoxSourceType = TorBoxSourceType.fromSourceId(item.sourceId),
    ) {
        val parts = files.toTorBoxDebridAudioParts(DebridAudioProvider.TORBOX)
        val ready = item.copy(
            torBoxTorrentId = torrentId,
            torBoxFileId = null,
            mediaType = MediaType.AUDIOBOOK,
            format = parts.distinctFormatOrUnknown(),
            fileSize = parts.sumOf { it.size },
            torBoxAudioParts = DebridAudioParts.encode(parts),
            downloadStatus = DownloadStatus.READY,
            downloadError = null,
        )
        libraryRepository.update(ready)
        markMatchingSource(uiState, ready)

        if (!manual && !canAutoDownload()) {
            uiState.value = uiState.value.copy(
                item = uiState.value.item?.mergeDownloadState(ready),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = readyToDownloadMessage("TorBox"),
                sourceActionError = null,
            )
            return
        }

        val token = tokenProvider.getToken().orEmpty()
        if (token.isBlank()) {
            markDownloadFailed(ready, "Add your TorBox API key in Settings before downloading.")
            return
        }

        val downloading = ready.copy(
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        libraryRepository.update(downloading)
        markMatchingSource(uiState, downloading)
        uiState.value = uiState.value.copy(
            item = uiState.value.item?.mergeDownloadState(downloading),
            sourceAddingId = downloading.sourceId,
            pendingFiles = emptyList(),
            pendingLibraryItemId = null,
            pendingTorrentId = null,
            downloadProgress = 0f,
            sourceActionMessage = "Downloading audiobook parts",
            sourceActionError = null,
        )
        downloadGroupedTorBoxAudioParts(downloading, parts, token, sourceType)
    }

    suspend fun maybeDownloadRealDebridFile(
        item: LibraryItemEntity,
        torrentId: String,
        file: RealDebridDownloadableFile,
        manual: Boolean,
    ) {
        if (!manual && !canAutoDownload()) {
            val ready = item.copy(
                realDebridTorrentId = torrentId,
                realDebridFileId = file.id,
                mediaType = file.mediaType,
                format = file.format,
                fileSize = file.size,
                downloadStatus = DownloadStatus.READY,
                downloadError = null,
            )
            libraryRepository.update(ready)
            markMatchingSource(uiState, ready)
            uiState.value = uiState.value.copy(
                item = uiState.value.item?.mergeDownloadState(ready),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = readyToDownloadMessage("Real-Debrid"),
                sourceActionError = null,
            )
            return
        }

        downloadRealDebridFile(item, torrentId, file)
    }

    suspend fun maybeDownloadGroupedRealDebridAudioParts(
        item: LibraryItemEntity,
        torrentId: String,
        files: List<RealDebridDownloadableFile>,
        manual: Boolean,
    ) {
        val parts = files.toRealDebridAudioParts(DebridAudioProvider.REAL_DEBRID)
        val ready = item.copy(
            realDebridTorrentId = torrentId,
            realDebridFileId = null,
            mediaType = MediaType.AUDIOBOOK,
            format = parts.distinctFormatOrUnknown(),
            fileSize = parts.sumOf { it.size },
            torBoxAudioParts = DebridAudioParts.encode(parts),
            downloadStatus = DownloadStatus.READY,
            downloadError = null,
        )
        libraryRepository.update(ready)
        markMatchingSource(uiState, ready)

        if (!manual && !canAutoDownload()) {
            uiState.value = uiState.value.copy(
                item = uiState.value.item?.mergeDownloadState(ready),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = readyToDownloadMessage("Real-Debrid"),
                sourceActionError = null,
            )
            return
        }

        downloadGroupedRealDebridAudioParts(ready, torrentId, files)
    }

    suspend fun scheduleDebridRetry(item: LibraryItemEntity) {
        if (item.id <= 0L || !item.localFilePath.isNullOrBlank()) {
            return
        }
        val resumable = item.downloadStatus in resumableDownloadStatuses ||
            DownloadAttemptPolicy.isRetryEligible(item)
        if (!resumable) {
            return
        }
        val settings = userSettingsDao.get()
        DebridDownloadRetryWorker.enqueue(
            context = appContext,
            allowMobileDataDownloads = settings?.allowMobileDataDownloads == true,
        )
    }

    suspend fun markDownloadFailed(item: LibraryItemEntity, message: String) {
        val isTransient = DownloadAttemptPolicy.isTransientDownloadError(
            // The download pipeline surfaces failures as IllegalStateException with the
            // synthesized message, so classify off the message text.
            IllegalStateException(message),
        )
        val failed = item.copy(
            downloadStatus = DownloadStatus.FAILED,
            downloadError = message,
        )
        libraryRepository.update(failed)
        markMatchingSource(uiState, failed)
        // For transient failures (a flaky CDN, a momentary connection reset) hand off to the
        // background worker so it auto-retries up to the budget instead of forcing the user to
        // tap Retry. Terminal failures surface as a hard error for the user to act on.
        val eligibleForAutoRetry = isTransient && DownloadAttemptPolicy.isRetryEligible(failed)
        if (eligibleForAutoRetry) {
            scheduleDebridRetry(failed)
        }
        uiState.value = if (eligibleForAutoRetry) {
            uiState.value.copy(
                item = uiState.value.item?.mergeDownloadState(failed),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = "Download interrupted\u2014retrying automatically\u2026",
                sourceActionError = null,
            )
        } else {
            uiState.value.copy(
                item = uiState.value.item?.mergeDownloadState(failed),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionError = message,
                sourceActionMessage = null,
            )
        }
    }

    fun readyToDownloadMessage(provider: String): String =
        "Ready in $provider. Tap Download to save it to this device."

    private suspend fun canAutoDownload(): Boolean {
        val settings = userSettingsDao.get()
        return AutoDownloadPolicy.canAutoDownload(
            allowMobileDataDownloads = settings?.allowMobileDataDownloads == true,
            isWifiConnected = downloadNetworkPolicy.isWifiConnected(),
            hasInternetConnection = downloadNetworkPolicy.hasInternetConnection(),
        )
    }

    /** Shared with Home so both screens agree; see [DownloadProgressDisplay]. */
    private fun activeDownloadProgress(item: LibraryItemEntity): Float? =
        DownloadProgressDisplay.fractionOrNull(item.downloadStatus, item.downloadProgress)

    private suspend fun queueTransfer(item: LibraryItemEntity) {
        val id = upsertLibraryItem(libraryRepository, item.copy(
            downloadStatus = DownloadStatus.QUEUED,
            downloadError = null,
            downloadCancellationRequested = false,
        ))
        val queued = item.copy(
            id = id,
            downloadStatus = DownloadStatus.QUEUED,
            downloadError = null,
            downloadCancellationRequested = false,
        )
        markMatchingSource(uiState, queued)
        val settings = userSettingsDao.get()
        DebridDownloadRetryWorker.enqueueItem(appContext, queued.id, settings?.allowMobileDataDownloads == true)
        // The row may have only just been created (download straight from a
        // search result), so this is the first point its progress is observable.
        observeDownloadState(queued.id)
        uiState.value = uiState.value.copy(
            item = uiState.value.item?.mergeDownloadState(queued),
            sourceAddingId = queued.sourceId,
            downloadProgress = null,
            sourceActionMessage = "Download queued",
            sourceActionError = null,
            pendingFiles = emptyList(),
            pendingLibraryItemId = null,
            pendingTorrentId = null,
        )
    }

    private suspend fun prepareDirectTorBoxItem(target: LibraryItemEntity): LibraryItemEntity {
        val existing = libraryRepository.findBySource(target.source.name, target.sourceId)
        val metadata = uiState.value.item
        val savedMetadata = metadata?.takeIf { it.id > 0L }
        val baseItem = existing ?: savedMetadata ?: target
        val identitySource = if (existing == null && savedMetadata != null) savedMetadata.source else target.source
        val identitySourceId = if (existing == null && savedMetadata != null) {
            libraryIdentitySourceId(savedMetadata)
        } else {
            target.sourceId.ifBlank { target.remoteUrl.orEmpty().hashCode().toString() }
        }
        val torBoxSourceId = parseTorBoxSourceId(target.sourceId)
        val description = LibrarySynopsisPolicy.preferForLibrary(metadata?.description, target.description)

        return baseItem.copy(
            title = metadata?.title ?: target.title,
            author = metadata?.author ?: target.author,
            description = description,
            seriesName = metadata?.seriesName ?: target.seriesName,
            seriesNumber = metadata?.seriesNumber ?: target.seriesNumber,
            coverUrl = target.coverUrl ?: metadata?.coverUrl,
            mediaType = target.mediaType,
            format = target.format,
            source = identitySource,
            sourceId = identitySourceId,
            fileSize = target.fileSize.takeIf { it > 0L } ?: baseItem.fileSize,
            remoteUrl = target.remoteUrl,
            localPartPaths = target.localPartPaths ?: baseItem.localPartPaths,
            torBoxAudioParts = target.torBoxAudioParts ?: baseItem.torBoxAudioParts,
            torBoxTorrentId = target.torBoxTorrentId ?: torBoxSourceId?.itemId,
            torBoxFileId = target.torBoxFileId ?: torBoxSourceId?.fileId,
        )
    }

    private fun parseTorBoxSourceId(sourceId: String): ParsedTorBoxSourceId? {
        val parts = sourceId.split(":")
        if (parts.size < 3 || !parts[0].equals("torbox", ignoreCase = true)) {
            return null
        }
        val itemId = parts.getOrNull(2)?.toIntOrNull() ?: return null
        val fileId = parts.getOrNull(3)?.toIntOrNull()
        return ParsedTorBoxSourceId(itemId, fileId)
    }
}
