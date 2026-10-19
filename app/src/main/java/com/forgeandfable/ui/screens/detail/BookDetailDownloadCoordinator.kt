package com.forgeandfable.ui.screens.detail

import android.content.Context
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.download.DownloadContentCandidate
import com.forgeandfable.data.download.DownloadContentSelection
import com.forgeandfable.data.download.DownloadContentSelectionPolicy
import com.forgeandfable.data.download.DownloadNetworkPolicy
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridDownloadableFile
import com.forgeandfable.data.repository.RealDebridReadiness
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxCreateResult
import com.forgeandfable.data.repository.TorBoxDownloadableFile
import com.forgeandfable.data.repository.TorBoxReadiness
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.LibrarySynopsisPolicy
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.RealDebridSourceIdentity
import com.forgeandfable.domain.download.DownloadQueueControlPolicy
import com.forgeandfable.domain.download.DownloadQueueController
import com.forgeandfable.domain.player.DebridCacheProvider
import com.forgeandfable.ui.screens.settings.DebridDownloadProviderSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns the device-download side of debrid on the book detail screen: submitting
 * torrents and other sources, polling provider readiness, resuming interrupted
 * downloads, and choosing which file to download. Debrid stream preparation
 * lives in [BookDetailDebridStreamCoordinator]; once a source is ready the
 * actual transfer is executed by [BookDetailTransferQueuer]. Submit/prepare
 * helpers shared by all of them live in `BookDetailDebridShared.kt`. Everything
 * writes through the same [MutableStateFlow] as the ViewModel.
 */
internal class BookDetailDownloadCoordinator(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<BookDetailUiState>,
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
    private val tokenProvider: TokenProvider,
    private val userSettingsDao: UserSettingsDao,
    private val downloadNetworkPolicy: DownloadNetworkPolicy,
    private val appContext: Context,
    private val downloadQueueController: DownloadQueueController,
    /** Called once the user picks a file for a torrent they meant to stream. */
    private val onStreamFileChosen: (LibraryItemEntity) -> Unit = {},
) {
    private val transferQueuer = BookDetailTransferQueuer(
        scope = scope,
        uiState = uiState,
        libraryRepository = libraryRepository,
        tokenProvider = tokenProvider,
        userSettingsDao = userSettingsDao,
        downloadNetworkPolicy = downloadNetworkPolicy,
        appContext = appContext,
    )
    private val autoResumingItemIds = mutableSetOf<Long>()
    private var pendingDownloadProceed: (suspend () -> Unit)? = null

    // ── Entry points used by the ViewModel ─────────────────────

    fun addSource(target: LibraryItemEntity) {
        scope.launch {
            checkNetworkBeforeDownload(target, isRetry = false) {
                startAddSourceDownload(target)
            }
        }
    }

    /**
     * Offers the multi-file picker for a torrent the user wants to *stream*.
     *
     * The picker itself is the download path's, unchanged; only what happens
     * after the pick differs. Before this, a multi-file torrent could be chosen
     * for download but simply failed to stream, because the stream path had no
     * way to ask the question.
     */
    suspend fun showStreamFileChoice(
        item: LibraryItemEntity,
        torrentId: String,
        provider: DebridCacheProvider,
    ) {
        val files = when (provider) {
            DebridCacheProvider.TORBOX -> {
                val numeric = torrentId.toIntOrNull() ?: return
                val torrent = torBoxRepository.fetchRemoteItem(
                    TorBoxSourceType.TORRENT,
                    numeric,
                    TorBoxRepository.extractInfoHash(item.remoteUrl.orEmpty()),
                ).getOrNull() ?: return
                (torBoxRepository.readiness(torrent) as? TorBoxReadiness.Ready)
                    ?.files
                    ?.map { it.toPendingFile() }
                    .orEmpty()
            }
            DebridCacheProvider.REAL_DEBRID -> {
                val torrent = realDebridRepository.fetchTorrent(torrentId).getOrNull() ?: return
                (realDebridRepository.readiness(torrent) as? RealDebridReadiness.Ready)
                    ?.files
                    ?.map { it.toPendingFile() }
                    .orEmpty()
            }
        }
        if (files.isEmpty()) return
        uiState.update { it.copy(
            sourceAddingId = null,
            pendingFiles = files,
            pendingLibraryItemId = item.id,
            pendingTorrentId = torrentId,
            pendingFileChoiceIntent = PendingFileChoiceIntent.STREAM,
            sourceActionMessage = "Choose an audiobook file to play",
            sourceActionError = null,
        ) }
    }

    fun chooseDebridFile(file: DebridDownloadableFile) {
        scope.launch {
            val itemId = uiState.value.pendingLibraryItemId ?: return@launch
            val torrentId = uiState.value.pendingTorrentId ?: return@launch
            val item = libraryRepository.getById(itemId) ?: return@launch
            if (uiState.value.pendingFileChoiceIntent == PendingFileChoiceIntent.STREAM) {
                chooseStreamFile(item, file)
                return@launch
            }
            runWithDownloadLock(item.id) {
                when (file.provider) {
                    DownloadProvider.TORBOX -> {
                        val torBoxTorrentId = torrentId.toIntOrNull() ?: return@runWithDownloadLock
                        transferQueuer.downloadTorBoxFile(
                            item,
                            torBoxTorrentId,
                            file.toTorBoxFile(),
                        )
                    }
                    DownloadProvider.REAL_DEBRID -> transferQueuer.downloadRealDebridFile(item, torrentId, file.toRealDebridFile())
                }
            }
        }
    }

    /**
     * Records the picked file on the row and hands back to the stream path.
     *
     * Writing the provider file id is all that is needed: with a torrent id and
     * a file id present the row satisfies
     * [com.forgeandfable.ui.screens.detail.AudiobookSourceActionPolicy.isStreamEligible],
     * so the ordinary stream flow can play it without preparing anything again.
     */
    private suspend fun chooseStreamFile(item: LibraryItemEntity, file: DebridDownloadableFile) {
        val resolved = when (file.provider) {
            DownloadProvider.TORBOX -> item.copy(
                torBoxFileId = file.id,
                mediaType = file.mediaType,
                format = file.format,
                fileSize = file.size,
            )
            DownloadProvider.REAL_DEBRID -> item.copy(
                realDebridFileId = file.id,
                mediaType = file.mediaType,
                format = file.format,
                fileSize = file.size,
            )
        }.copy(
            streamPrepareTorrentId = null,
            streamPrepareProvider = null,
            streamPrepareStartedAt = null,
        )
        libraryRepository.update(resolved)
        markMatchingSource(uiState, resolved)
        uiState.update { it.copy(
            item = it.item?.mergeDownloadState(resolved),
            pendingFiles = emptyList(),
            pendingLibraryItemId = null,
            pendingTorrentId = null,
            pendingFileChoiceIntent = PendingFileChoiceIntent.DOWNLOAD,
            sourceActionMessage = null,
            sourceActionError = null,
        ) }
        onStreamFileChosen(resolved)
    }

    fun retryPendingDownload() {
        scope.launch {
            val stateItem = uiState.value.item ?: return@launch
            val savedItem = stateItem.id.takeIf { it > 0 }?.let { libraryRepository.getById(it) } ?: stateItem
            if (BookDetailDownloadResumePolicy.shouldResumeDownload(savedItem)) {
                checkNetworkBeforeDownload(savedItem, isRetry = false) {
                    val acquired = runWithDownloadLock(savedItem.id) {
                        resumeSavedDownload(savedItem, manual = true)
                    }
                    if (!acquired) {
                        uiState.update { it.withDownloadAlreadyRunning() }
                    }
                }
            } else {
                // A manual Retry on a failed item always resets the automatic-retry budget so
                // the user gets a clean full set of attempts, regardless of how many
                // background retries already ran.
                val resetItem = if (savedItem.downloadStatus == DownloadStatus.FAILED && savedItem.retryCount > 0) {
                    savedItem.copy(retryCount = 0, downloadError = null).also {
                        libraryRepository.update(it)
                    }
                } else {
                    savedItem
                }
                uiState.update { it.copy(
                    sourceActionError = null,
                    sourceActionMessage = "Retrying download\u2026",
                ) }
                checkNetworkBeforeDownload(resetItem, isRetry = true) {
                    startAddSourceDownload(resetItem)
                }
            }
        }
    }

    fun confirmPendingDownload() {
        val proceed = pendingDownloadProceed
        pendingDownloadProceed = null
        uiState.update { it.copy(
            pendingDownloadConfirmation = null,
            pendingDownloadIsRetry = false,
        ) }
        proceed?.let { action ->
            scope.launch { action() }
        }
    }

    fun dismissPendingDownload() {
        pendingDownloadProceed = null
        uiState.update { it.copy(
            pendingDownloadConfirmation = null,
            pendingDownloadIsRetry = false,
        ) }
    }

    fun observeDownloadState(itemId: Long) = transferQueuer.observeDownloadState(itemId)

    fun stopObserving() = transferQueuer.stopObserving()

    fun autoResumeDownloads(sourceResults: List<SourceResult>) {
        sourceResults
            .flatMap { it.items }
            .distinctBy { it.id.takeIf { id -> id > 0 } ?: it.sourceId.hashCode().toLong() }
            .forEach { autoResumeDownload(it, manual = false) }
    }

    fun autoResumeDownload(item: LibraryItemEntity, manual: Boolean) {
        if (!BookDetailDownloadResumePolicy.shouldAttemptAutoResume(item, manual)) {
            return
        }
        if (!autoResumingItemIds.add(item.id)) {
            return
        }
        scope.launch {
            if (!DebridDownloadLocks.tryAcquire(item.id)) {
                autoResumingItemIds.remove(item.id)
                return@launch
            }
            try {
                resumeSavedDownload(item, manual)
            } finally {
                DebridDownloadLocks.release(item.id)
                autoResumingItemIds.remove(item.id)
            }
        }
    }

    // ── Download start / resume ────────────────────────────────

    private suspend fun checkNetworkBeforeDownload(
        item: LibraryItemEntity,
        isRetry: Boolean,
        proceed: suspend () -> Unit,
    ) {
        if (!downloadNetworkPolicy.hasInternetConnection()) {
            uiState.update { it.copy(
                sourceActionMessage = null,
                sourceActionError = "No validated internet connection. Check your network and try again.",
            ) }
            return
        }
        val allowMobileDataDownloads = userSettingsDao.get()?.allowMobileDataDownloads == true
        if (downloadNetworkPolicy.isWifiConnected() || allowMobileDataDownloads) {
            proceed()
            return
        }
        pendingDownloadProceed = proceed
        uiState.update { it.copy(
            pendingDownloadConfirmation = item,
            pendingDownloadIsRetry = isRetry,
        ) }
    }

    private suspend fun startAddSourceDownload(target: LibraryItemEntity) {
        if (
            target.id > 0L &&
            DownloadQueueControlPolicy.canResume(
                status = target.downloadStatus,
                cancellationRequested = target.downloadCancellationRequested,
            )
        ) {
            downloadQueueController.resumeItem(target.id)
            uiState.update { it.copy(
                sourceAddingId = target.sourceId,
                sourceActionMessage = "Download resumed",
                sourceActionError = null,
            ) }
            transferQueuer.observeDownloadState(target.id)
            return
        }

        if (BookDetailDownloadResumePolicy.shouldResumeDownload(target)) {
            runWithDownloadLock(target.id) {
                resumeSavedDownload(target, manual = true)
            }
            return
        }

        val remote = target.remoteUrl
        if (
            remote.isNullOrBlank() &&
            target.torBoxTorrentId == null &&
            target.realDebridTorrentId == null &&
            !DownloadSourcePolicy.canDirectDownloadTorBoxSource(target)
        ) {
            uiState.update { it.copy(
                sourceActionError = "This source has no downloadable URL.",
                sourceActionMessage = null,
            ) }
            return
        }

        uiState.update { it.copy(
            sourceAddingId = target.sourceId,
            sourceActionError = null,
            sourceActionMessage = "Starting download...",
        ) }

        val settings = userSettingsDao.get() ?: UserSettingsEntity()
        val (torBoxEnabled, realDebridEnabled) = DebridDownloadProviderSelection.normalize(
            torBoxEnabled = settings.torBoxEnabled,
            realDebridEnabled = settings.realDebridEnabled,
        )
        val shouldUseRealDebrid = realDebridEnabled &&
            DownloadSourcePolicy.canStartRealDebridDownload(target)
        val shouldUseTorBox = torBoxEnabled &&
            DownloadSourcePolicy.canStartTorBoxDownload(target)
        val torBoxAddSourceType = DownloadSourcePolicy.torBoxAddSourceType(target)

        if (shouldUseRealDebrid) {
            startRealDebridSource(target, remote.orEmpty())
        } else if (realDebridEnabled) {
            uiState.update { it.copy(
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = null,
                sourceActionError = "Real-Debrid cannot download this source.",
            ) }
        } else if (shouldUseTorBox || (torBoxEnabled && torBoxAddSourceType != null)) {
            startTorBoxSource(target, remote, torBoxAddSourceType)
        } else if (torBoxEnabled) {
            uiState.update { it.copy(
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = null,
                sourceActionError = "TorBox cannot download this source. Enable Real-Debrid in Settings to use this link.",
            ) }
        } else {
            uiState.update { it.copy(
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = null,
                sourceActionError = "Choose a download provider in Settings before downloading.",
            ) }
        }
    }

    private suspend fun resumeSavedDownload(item: LibraryItemEntity, manual: Boolean) {
        val savedItem = item.id.takeIf { it > 0 }?.let { libraryRepository.getById(it) } ?: item
        if (!BookDetailDownloadResumePolicy.shouldResumeDownload(savedItem)) return
        if (savedItem.realDebridTorrentId != null || savedItem.source == ContentSource.REAL_DEBRID) {
            if (savedItem.realDebridTorrentId.isNullOrBlank() &&
                !DownloadSourcePolicy.isMagnetUrl(savedItem.remoteUrl) &&
                !savedItem.remoteUrl.isNullOrBlank()
            ) {
                transferQueuer.downloadDirectRealDebridLink(savedItem, savedItem.remoteUrl)
                return
            }
            uiState.update { it.copy(
                item = it.item?.mergeDownloadState(savedItem),
                sourceAddingId = savedItem.sourceId,
                sourceActionMessage = "Checking Real-Debrid",
                sourceActionError = null,
            ) }
            waitForRealDebridAndMaybeDownload(savedItem, manual)
            return
        }
        if (DownloadSourcePolicy.canDirectDownloadTorBoxSource(savedItem)) {
            transferQueuer.downloadDirectTorBoxSource(savedItem)
            return
        }
        uiState.update { it.copy(
            item = it.item?.mergeDownloadState(savedItem),
            sourceAddingId = savedItem.sourceId,
            sourceActionMessage = when (savedItem.downloadStatus) {
                DownloadStatus.READY -> "Downloading to device"
                DownloadStatus.DOWNLOADING -> "Downloading to device"
                else -> "Checking TorBox"
            },
            sourceActionError = null,
        ) }
        waitForTorBoxAndMaybeDownload(
            savedItem,
            TorBoxRepository.extractInfoHash(savedItem.remoteUrl.orEmpty()),
            manual,
            sourceType = TorBoxSourceType.fromSourceId(savedItem.sourceId),
        )
    }

    // ── TorBox flows ───────────────────────────────────────────

    private suspend fun startTorBoxSource(
        target: LibraryItemEntity,
        remote: String?,
        addSourceType: TorBoxSourceType? = null,
    ) {
        if (DownloadSourcePolicy.canDirectDownloadTorBoxSource(target)) {
            transferQueuer.downloadDirectTorBoxSource(target)
        } else if (target.torBoxTorrentId != null && !DownloadSourcePolicy.canStartTorBoxDownload(remote)) {
            val sourceType = TorBoxSourceType.fromSourceId(target.sourceId)
            val queuedItem = target.copy(
                downloadStatus = DownloadStatus.QUEUED,
                downloadError = null,
            )
            val newId = upsertLibraryItem(libraryRepository, queuedItem)
            val savedItem = queuedItem.copy(id = newId)
            markMatchingSource(uiState, savedItem)
            uiState.update { it.copy(
                item = it.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking TorBox",
                sourceActionError = null,
            ) }
            waitForTorBoxAndMaybeDownload(savedItem, fallbackHash = null, manual = true, sourceType = sourceType)
        } else if (DownloadSourcePolicy.canStartTorBoxDownload(remote)) {
            val remoteForTorBox = remote.orEmpty()
            val preparedItem = prepareLibraryItem(uiState, libraryRepository, audibleRepository, target, remoteForTorBox)
            val createResult = if (preparedItem.torBoxTorrentId == null) {
                submitTorBoxTorrent(uiState, torBoxRepository, remoteForTorBox) ?: return
            } else {
                TorBoxCreateResult(
                    torrentId = preparedItem.torBoxTorrentId,
                    hash = TorBoxRepository.extractInfoHash(remoteForTorBox),
                )
            }
            val queuedItem = preparedItem.copy(
                torBoxTorrentId = createResult.torrentId,
                downloadStatus = DownloadStatus.QUEUED,
                downloadError = null,
            )
            val newId = upsertLibraryItem(libraryRepository, queuedItem)
            val savedItem = queuedItem.copy(id = newId)
            markMatchingSource(uiState, savedItem)

            uiState.update { it.copy(
                item = it.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking TorBox queue",
                sourceActionError = null,
            ) }
            waitForTorBoxAndMaybeDownload(savedItem, createResult.hash, manual = false)
        } else if (addSourceType == TorBoxSourceType.USENET || addSourceType == TorBoxSourceType.WEBDL) {
            val remoteForTorBox = remote.orEmpty()
            val createResult = submitTorBoxSource(addSourceType, remoteForTorBox, target.title) ?: return
            val itemId = createResult.torrentId
            if (itemId == null) {
                uiState.update { it.copy(
                    sourceAddingId = null,
                    downloadProgress = null,
                    sourceActionMessage = null,
                    sourceActionError = "TorBox accepted the source but did not return a ${addSourceType.label} ID.",
                ) }
                return
            }
            val torBoxSourceId = addSourceType.sourceId(itemId)
            val torBoxPreparedItem = prepareLibraryItem(
                uiState = uiState,
                libraryRepository = libraryRepository,
                audibleRepository = audibleRepository,
                target = target,
                remote = remoteForTorBox,
                identitySourceOverride = ContentSource.TORBOX,
                identitySourceIdOverride = torBoxSourceId,
            )
            val queuedItem = torBoxPreparedItem.copy(
                torBoxTorrentId = itemId,
                torBoxFileId = null,
                downloadStatus = DownloadStatus.QUEUED,
                downloadError = null,
            )
            val newId = upsertLibraryItem(libraryRepository, queuedItem)
            val savedItem = queuedItem.copy(id = newId)
            markMatchingSource(uiState, savedItem)

            uiState.update { it.copy(
                item = it.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking TorBox ${addSourceType.label}",
                sourceActionError = null,
            ) }
            waitForTorBoxAndMaybeDownload(savedItem, fallbackHash = null, manual = false, sourceType = addSourceType)
        } else {
            uiState.update { it.copy(
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = null,
                sourceActionError = DownloadSourcePolicy.TORBOX_ONLY_ERROR,
            ) }
        }
    }

    private suspend fun submitTorBoxSource(
        sourceType: TorBoxSourceType,
        remote: String,
        name: String,
    ): TorBoxCreateResult? {
        val sourceResult = when (sourceType) {
            TorBoxSourceType.TORRENT -> torBoxRepository.submitTorrent(remote)
            TorBoxSourceType.USENET -> torBoxRepository.submitUsenet(remote, name)
            TorBoxSourceType.WEBDL -> torBoxRepository.submitWebDownload(remote, name)
        }
        val createResult = sourceResult.getOrNull()
        if (sourceResult.isFailure || createResult == null) {
            uiState.update { it.copy(
                sourceAddingId = null,
                sourceActionError = providerActionError(
                    sourceResult.exceptionOrNull(),
                    "Failed to queue ${sourceType.label} on TorBox",
                ),
                sourceActionMessage = null,
            ) }
            return null
        }
        return createResult
    }

    private suspend fun waitForTorBoxAndMaybeDownload(
        item: LibraryItemEntity,
        fallbackHash: String? = null,
        manual: Boolean = false,
        sourceType: TorBoxSourceType = TorBoxSourceType.fromSourceId(item.sourceId),
    ) {
        var currentItem = item
        repeat(TORBOX_POLL_ATTEMPTS) { attempt ->
            val torrentId = currentItem.torBoxTorrentId
            val hash = fallbackHash ?: TorBoxRepository.extractInfoHash(currentItem.remoteUrl.orEmpty())
            val torrentResult = torBoxRepository.fetchRemoteItem(sourceType, torrentId, hash)
            val torrent = torrentResult.getOrNull()

            if (torrentResult.isFailure) {
                // A newly-created WebDL/Usenet item can briefly be absent from `mylist`, and
                // TorBox status endpoints occasionally return a transient error while their
                // caches converge. The create request already succeeded, so a failed status
                // check is not evidence that the download itself failed. Persist WAITING and
                // keep polling; WorkManager also picks this item up if the screen/app closes.
                currentItem = updateWaiting(
                    currentItem,
                    "TorBox status is temporarily unavailable. Retrying automatically.",
                )
            } else if (torrent == null) {
                val queued = torBoxRepository.isQueued(sourceType, torrentId, hash).getOrDefault(false)
                currentItem = updateWaiting(
                    currentItem,
                    if (queued) {
                        "In TorBox queue. It will move to downloads when TorBox starts it."
                    } else {
                        "Waiting for TorBox to show queued item"
                    },
                )
            } else {
                when (val readiness = torBoxRepository.readiness(torrent)) {
                    is TorBoxReadiness.Failed -> {
                        transferQueuer.markDownloadFailed(currentItem, readiness.reason)
                        return
                    }
                    is TorBoxReadiness.Waiting -> {
                        currentItem = updateWaiting(
                            currentItem.copy(torBoxTorrentId = torrent.id),
                            readiness.status,
                        )
                    }
                    is TorBoxReadiness.Ready -> {
                        currentItem = currentItem.copy(
                            torBoxTorrentId = torrent.id,
                            downloadStatus = DownloadStatus.READY,
                            downloadError = null,
                        )
                        libraryRepository.update(currentItem)

                        if (readiness.files.isEmpty()) {
                            transferQueuer.markDownloadFailed(currentItem, "TorBox is ready but no book/audio files were found")
                            return
                        }

                        when (val selection = DownloadContentSelectionPolicy.select(
                            requestedMediaType = currentItem.mediaType,
                            files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                            selectedFileId = currentItem.torBoxFileId,
                        )) {
                            is DownloadContentSelection.Single -> {
                                val chosen = readiness.files.firstOrNull { it.id == selection.fileId }
                                if (chosen == null) {
                                    // Previously a `?.let`, so a selected file
                                    // the provider no longer lists left the item
                                    // parked in READY with no error and no
                                    // transfer ever starting.
                                    transferQueuer.markDownloadFailed(
                                        currentItem,
                                        "TorBox no longer lists the selected file. Try another version.",
                                    )
                                } else {
                                    transferQueuer.maybeDownloadTorBoxFile(currentItem, torrent.id, chosen, manual)
                                }
                            }
                            is DownloadContentSelection.GroupedAudio -> transferQueuer.maybeDownloadGroupedTorBoxAudioParts(
                                item = currentItem,
                                torrentId = torrent.id,
                                files = readiness.files.filter { it.id in selection.fileIds },
                                manual = manual,
                            )
                            is DownloadContentSelection.Choose -> showTorBoxFileChoice(currentItem, torrent.id, readiness.files, selection.fileIds)
                            DownloadContentSelection.Incompatible -> transferQueuer.markDownloadFailed(
                                currentItem,
                                DownloadContentSelectionPolicy.mismatchMessage(currentItem.mediaType),
                            )
                        }
                        return
                    }
                }
            }

            if (attempt < TORBOX_POLL_ATTEMPTS - 1) {
                delay(TORBOX_POLL_DELAY_MS)
            }
        }

        val torrentId = currentItem.torBoxTorrentId
        val hash = fallbackHash ?: TorBoxRepository.extractInfoHash(currentItem.remoteUrl.orEmpty())
        val stillQueued = torBoxRepository.isQueued(sourceType, torrentId, hash).getOrDefault(false)
        if (stillQueued) {
            updateWaiting(
                currentItem,
                "TorBox is preparing this download. This will continue automatically.",
            )
        } else {
            updateWaiting(
                currentItem,
                "TorBox accepted this request and is preparing it. This will continue automatically.",
            )
        }
    }

    // ── Real-Debrid flows ──────────────────────────────────────

    private suspend fun startRealDebridSource(target: LibraryItemEntity, remote: String) {
        val token = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).orEmpty()
        if (token.isBlank()) {
            uiState.update { it.copy(
                sourceAddingId = null,
                sourceActionError = "Add your Real-Debrid API token in Settings before downloading.",
                sourceActionMessage = null,
            ) }
            return
        }

        if (target.realDebridTorrentId != null || target.source == ContentSource.REAL_DEBRID) {
            val prepared = prepareDirectRealDebridItem(target).copy(
                downloadStatus = DownloadStatus.QUEUED,
                downloadError = null,
            )
            val newId = upsertLibraryItem(libraryRepository, prepared)
            val savedItem = prepared.copy(id = newId)
            markMatchingSource(uiState, savedItem)
            uiState.update { it.copy(
                item = it.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking Real-Debrid",
                sourceActionError = null,
            ) }
            waitForRealDebridAndMaybeDownload(savedItem, manual = true)
            return
        }

        if (DownloadSourcePolicy.isMagnetUrl(remote)) {
            val preparedItem = prepareRealDebridLibraryItem(uiState, libraryRepository, audibleRepository, target, remote)
            val createResult = submitRealDebridMagnet(uiState, realDebridRepository, remote) ?: return
            val queuedItem = preparedItem.copy(
                source = ContentSource.REAL_DEBRID,
                sourceId = RealDebridSourceIdentity.torrentSourceId(createResult.torrentId),
                realDebridTorrentId = createResult.torrentId,
                downloadStatus = DownloadStatus.QUEUED,
                downloadError = null,
            )
            val newId = upsertLibraryItem(libraryRepository, queuedItem)
            val savedItem = queuedItem.copy(id = newId)
            markMatchingSource(uiState, savedItem)
            uiState.update { it.copy(
                item = it.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking Real-Debrid",
                sourceActionError = null,
            ) }
            waitForRealDebridAndMaybeDownload(savedItem, manual = false)
        } else {
            val prepared = prepareRealDebridLibraryItem(uiState, libraryRepository, audibleRepository, target, remote).copy(
                source = ContentSource.REAL_DEBRID,
                sourceId = stableSourceId(target, remote),
                downloadStatus = DownloadStatus.DOWNLOADING,
                downloadError = null,
            )
            val newId = upsertLibraryItem(libraryRepository, prepared)
            transferQueuer.downloadDirectRealDebridLink(prepared.copy(id = newId), remote)
        }
    }

    private suspend fun waitForRealDebridAndMaybeDownload(
        item: LibraryItemEntity,
        manual: Boolean = false,
    ) {
        var currentItem = item
        val torrentId = currentItem.realDebridTorrentId
        if (torrentId.isNullOrBlank()) {
            transferQueuer.markDownloadFailed(currentItem, "Real-Debrid did not provide a torrent ID.")
            return
        }

        repeat(REAL_DEBRID_POLL_ATTEMPTS) { attempt ->
            val torrentResult = realDebridRepository.fetchTorrent(torrentId)
            val torrent = torrentResult.getOrNull()
            if (torrentResult.isFailure) {
                transferQueuer.markDownloadFailed(
                    currentItem,
                    providerActionError(
                        torrentResult.exceptionOrNull(),
                        "Failed to check Real-Debrid",
                    ),
                )
                return
            }
            if (torrent == null) {
                currentItem = updateWaiting(currentItem, "Waiting for Real-Debrid to show queued item")
            } else {
                when (val readiness = realDebridRepository.readiness(torrent)) {
                    is RealDebridReadiness.Failed -> {
                        transferQueuer.markDownloadFailed(currentItem, readiness.reason)
                        return
                    }
                    is RealDebridReadiness.Waiting -> {
                        currentItem = updateWaiting(currentItem, readiness.status)
                    }
                    is RealDebridReadiness.Ready -> {
                        currentItem = currentItem.copy(
                            realDebridTorrentId = torrent.id,
                            downloadStatus = DownloadStatus.READY,
                            downloadError = null,
                        )
                        libraryRepository.update(currentItem)
                        if (readiness.files.isEmpty()) {
                            transferQueuer.markDownloadFailed(currentItem, "Real-Debrid is ready but no book/audio files were found.")
                            return
                        }
                        when (val selection = DownloadContentSelectionPolicy.select(
                            requestedMediaType = currentItem.mediaType,
                            files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                            selectedFileId = currentItem.realDebridFileId,
                        )) {
                            is DownloadContentSelection.Single -> {
                                val chosen = readiness.files.firstOrNull { it.id == selection.fileId }
                                if (chosen == null) {
                                    // See the TorBox twin above: a `?.let` here
                                    // swallowed the same failure silently.
                                    transferQueuer.markDownloadFailed(
                                        currentItem,
                                        "Real-Debrid no longer lists the selected file. Try another version.",
                                    )
                                } else {
                                    transferQueuer.maybeDownloadRealDebridFile(currentItem, torrent.id, chosen, manual)
                                }
                            }
                            is DownloadContentSelection.GroupedAudio -> transferQueuer.maybeDownloadGroupedRealDebridAudioParts(
                                item = currentItem,
                                torrentId = torrent.id,
                                files = readiness.files.filter { it.id in selection.fileIds },
                                manual = manual,
                            )
                            is DownloadContentSelection.Choose -> showRealDebridFileChoice(currentItem, torrent.id, readiness.files, selection.fileIds)
                            DownloadContentSelection.Incompatible -> transferQueuer.markDownloadFailed(
                                currentItem,
                                DownloadContentSelectionPolicy.mismatchMessage(currentItem.mediaType),
                            )
                        }
                        return
                    }
                }
            }

            if (attempt < REAL_DEBRID_POLL_ATTEMPTS - 1) {
                delay(REAL_DEBRID_POLL_DELAY_MS)
            }
        }

        updateWaiting(
            currentItem,
            "Real-Debrid is preparing this download. This will continue automatically.",
        )
    }

    // ── File choice + waiting ──────────────────────────────────

    private fun showTorBoxFileChoice(
        item: LibraryItemEntity,
        torrentId: Int,
        files: List<TorBoxDownloadableFile>,
        compatibleIds: List<Int>,
    ) {
        uiState.update { it.copy(
            sourceAddingId = null,
            pendingFiles = files.filter { it.id in compatibleIds }.map { it.toPendingFile() },
            pendingLibraryItemId = item.id,
            pendingTorrentId = torrentId.toString(),
            pendingFileChoiceIntent = PendingFileChoiceIntent.DOWNLOAD,
            sourceActionMessage = "Choose an audiobook file to download",
            sourceActionError = null,
        ) }
    }

    private fun showRealDebridFileChoice(
        item: LibraryItemEntity,
        torrentId: String,
        files: List<RealDebridDownloadableFile>,
        compatibleIds: List<Int>,
    ) {
        uiState.update { it.copy(
            sourceAddingId = null,
            pendingFiles = files.filter { it.id in compatibleIds }.map { it.toPendingFile() },
            pendingLibraryItemId = item.id,
            pendingTorrentId = torrentId,
            pendingFileChoiceIntent = PendingFileChoiceIntent.DOWNLOAD,
            sourceActionMessage = "Choose an audiobook file to download",
            sourceActionError = null,
        ) }
    }

    private suspend fun updateWaiting(item: LibraryItemEntity, message: String): LibraryItemEntity {
        val waiting = item.copy(
            downloadStatus = DownloadStatus.WAITING,
            downloadError = message,
        )
        libraryRepository.update(waiting)
        markMatchingSource(uiState, waiting)
        uiState.update { it.copy(
            item = it.item?.mergeDownloadState(waiting),
            sourceAddingId = waiting.sourceId,
            sourceActionMessage = message,
            sourceActionError = null,
        ) }
        transferQueuer.scheduleDebridRetry(waiting)
        return waiting
    }

    // ── Direct Real-Debrid item preparation ────────────────────

    private suspend fun prepareDirectRealDebridItem(target: LibraryItemEntity): LibraryItemEntity {
        val existing = libraryRepository.findBySource(target.source.name, target.sourceId)
        val metadata = uiState.value.item
        val savedMetadata = metadata?.takeIf { it.id > 0L }
        val baseItem = existing ?: savedMetadata ?: target
        val identitySource = if (existing == null && savedMetadata != null) savedMetadata.source else target.source
        val identitySourceId = if (existing == null && savedMetadata != null) {
            target.sourceId.ifBlank { libraryIdentitySourceId(savedMetadata) }
        } else {
            target.sourceId.ifBlank { target.remoteUrl.orEmpty().hashCode().toString() }
        }

        return baseItem.copy(
            title = metadata?.title ?: target.title,
            author = metadata?.author ?: target.author,
            description = LibrarySynopsisPolicy.preferForLibrary(metadata?.description, target.description),
            seriesName = metadata?.seriesName ?: target.seriesName,
            seriesNumber = metadata?.seriesNumber ?: target.seriesNumber,
            coverUrl = target.coverUrl ?: metadata?.coverUrl,
            mediaType = target.mediaType,
            format = target.format,
            source = identitySource,
            sourceId = identitySourceId,
            fileSize = target.fileSize.takeIf { it > 0L } ?: baseItem.fileSize,
            remoteUrl = target.remoteUrl,
            realDebridTorrentId = target.realDebridTorrentId,
            realDebridFileId = target.realDebridFileId,
        )
    }

    // ── Pending-file conversions ────────────────────────────────

    private fun TorBoxDownloadableFile.toPendingFile(): DebridDownloadableFile =
        DebridDownloadableFile(
            provider = DownloadProvider.TORBOX,
            id = id,
            name = name,
            path = path,
            size = size,
            mediaType = mediaType,
            format = format,
            downloadUrl = downloadUrl,
        )

    private fun RealDebridDownloadableFile.toPendingFile(): DebridDownloadableFile =
        DebridDownloadableFile(
            provider = DownloadProvider.REAL_DEBRID,
            id = id,
            name = name,
            path = path,
            size = size,
            mediaType = mediaType,
            format = format,
            linkIndex = linkIndex,
        )

    private fun DebridDownloadableFile.toTorBoxFile(): TorBoxDownloadableFile =
        TorBoxDownloadableFile(
            id = id,
            name = name,
            path = path,
            size = size,
            mediaType = mediaType,
            format = format,
            downloadUrl = downloadUrl,
        )

    private fun DebridDownloadableFile.toRealDebridFile(): RealDebridDownloadableFile =
        RealDebridDownloadableFile(
            id = id,
            name = name,
            path = path,
            size = size,
            mediaType = mediaType,
            format = format,
            linkIndex = linkIndex,
        )
}
