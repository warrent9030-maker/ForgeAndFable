package com.forgeandfable.domain.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.download.AutoDownloadPolicy
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.data.download.DownloadContentCandidate
import com.forgeandfable.data.download.DownloadContentSelection
import com.forgeandfable.data.download.DownloadContentSelectionPolicy
import com.forgeandfable.data.download.DownloadNetworkPolicy
import com.forgeandfable.data.download.MultipartDownloadResumePolicy
import com.forgeandfable.data.download.TransferIdentityPolicy
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridDownloadableFile
import com.forgeandfable.data.repository.RealDebridReadiness
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxDownloadableFile
import com.forgeandfable.data.repository.TorBoxReadiness
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.security.SensitiveDataRedactor
import com.forgeandfable.ui.screens.detail.DownloadSourcePolicy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

@HiltWorker
class DebridDownloadRetryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val libraryRepository: LibraryRepository,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
    private val tokenProvider: TokenProvider,
    private val userSettingsDao: UserSettingsDao,
    private val appStorageDownloader: AppStorageDownloader,
    private val downloadNetworkPolicy: DownloadNetworkPolicy,
    private val notifications: DownloadNotificationManager,
) : CoroutineWorker(appContext, workerParams) {
    private val activeStates = ConcurrentHashMap<Long, DownloadProgressState>()
    private val speedTrackers = ConcurrentHashMap<Long, DownloadProgressState.SpeedTracker>()
    private val lastProgressNotifyAt = ConcurrentHashMap<Long, Long>()

    override suspend fun getForegroundInfo(): ForegroundInfo =
        notifications.foregroundInfo(activeStates.values)

    override suspend fun doWork(): Result {
        // A long-running transfer must never proceed as an ordinary worker. A bounded retry
        // gives WorkManager time to establish the foreground service; after that the item is
        // left in a visible recoverable failure state rather than falsely reported healthy.
        val foregroundFailure = try {
            setForeground(getForegroundInfo())
            null
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            error
        }
        if (foregroundFailure != null) {
            val message = "Android could not start the foreground download. Tap Retry."
            markForegroundPromotionFailure(message)
            return if (ForegroundPromotionPolicy.shouldRetry(runAttemptCount)) {
                Result.retry()
            } else {
                Result.failure(workDataOf(KEY_ERROR to message))
            }
        }

        val settings = userSettingsDao.get()
        val canDownload = AutoDownloadPolicy.canAutoDownload(
            allowMobileDataDownloads = settings?.allowMobileDataDownloads == true,
            isWifiConnected = downloadNetworkPolicy.isWifiConnected(),
            hasInternetConnection = downloadNetworkPolicy.hasInternetConnection(),
        )
        if (!canDownload) return Result.retry()

        val requestedItemId = inputData.getLong(KEY_ITEM_ID, 0L)
        val pending = if (requestedItemId > 0L) {
            listOfNotNull(libraryRepository.getById(requestedItemId))
        } else {
            libraryRepository.getPendingDebridDownloads()
                .filter {
                    DebridDownloadRecoveryPolicy.includeInBatchRecovery(
                        mediaType = it.mediaType,
                        downloadStatus = it.downloadStatus,
                    )
                }
        }.filter { item -> item.localFilePath.isNullOrBlank() && item.isDebridPending() }
        var shouldRetry = false

        // Items that previously FAILED but are still within the automatic retry budget. We
        // promote them back to WAITING (and bump retryCount) so the existing
        // processTorBox/processRealDebrid logic re-resolves the URL and re-downloads. This is
        // what stops the user from having to tap Retry over and over for a transient blip.
        val retryable = if (requestedItemId > 0L) {
            emptyList()
        } else {
            libraryRepository.getRetryableFailedDownloads(DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS)
        }

        pending.forEach { item ->
            if (!DebridDownloadLocks.tryAcquire(item.id)) {
                shouldRetry = true
                return@forEach
            }
            try {
                when (processItem(item)) {
                    PendingResult.Completed -> Unit
                    PendingResult.Waiting -> shouldRetry = true
                    PendingResult.Skipped -> Unit
                }
            } finally {
                releaseTransfer(item)
            }
        }

        retryable.forEach { item ->
            if (!DebridDownloadLocks.tryAcquire(item.id)) {
                shouldRetry = true
                return@forEach
            }
            try {
                when (processFailedForRetry(item)) {
                    PendingResult.Completed -> Unit
                    PendingResult.Waiting -> shouldRetry = true
                    PendingResult.Skipped -> Unit
                }
            } finally {
                releaseTransfer(item)
            }
        }

        return if (shouldRetry) Result.retry() else Result.success()
    }

    private suspend fun releaseTransfer(item: LibraryItemEntity) {
        try {
            // A WorkManager cancellation can bypass the normal transfer result fold.
            // Keep the item lock until durable cancellation cleanup has completed.
            withContext(NonCancellable) {
                val latest = libraryRepository.getById(item.id)
                if (latest == null || latest.downloadCancellationRequested) {
                    discardPartialTransfers(latest ?: item)
                    notifications.cancelItem(item.id)
                }
            }
        } finally {
            DebridDownloadLocks.release(item.id)
        }
    }

    /**
     * Promotes a retry-eligible FAILED item back into the normal processing pipeline. Bumps
     * retryCount and sets WAITING so the standard readiness/URL-resolve/download logic in
     * [processItem] runs again. If the budget would be exhausted by this attempt we leave it
     * FAILED so the user sees a hard failure and can manually retry.
     */
    private suspend fun processFailedForRetry(item: LibraryItemEntity): PendingResult {
        val nextAttempt = item.retryCount + 1
        if (nextAttempt > DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS) {
            return PendingResult.Skipped
        }
        val promoted = item.copy(
            downloadStatus = DownloadStatus.WAITING,
            retryCount = nextAttempt,
            downloadError = "Retrying download\u2026",
        )
        libraryRepository.update(promoted)
        processItem(promoted)
        // Inspect the resulting state: a successful download completes the item; a re-failure
        // that is still within budget should keep the worker looping on WorkManager's backoff
        // so the user doesn't have to tap Retry; an exhausted budget is terminal.
        val after = libraryRepository.getById(item.id)
        return when {
            after == null -> PendingResult.Completed
            !after.localFilePath.isNullOrBlank() || after.downloadStatus == DownloadStatus.DOWNLOADED ->
                PendingResult.Completed
            DownloadAttemptPolicy.isRetryEligible(after) -> PendingResult.Waiting
            else -> PendingResult.Completed
        }
    }

    private suspend fun processItem(item: LibraryItemEntity): PendingResult {
        val fresh = libraryRepository.getById(item.id) ?: return PendingResult.Skipped
        if (!fresh.localFilePath.isNullOrBlank() || fresh.downloadStatus == DownloadStatus.DOWNLOADED) {
            return PendingResult.Skipped
        }
        if (fresh.downloadCancellationRequested || libraryRepository.isDownloadCancellationRequested(fresh.id)) {
            markCancelled(fresh)
            return PendingResult.Completed
        }
        if (fresh.downloadStatus == DownloadStatus.PAUSED) {
            return PendingResult.Skipped
        }
        return if (fresh.realDebridTorrentId != null || fresh.source == ContentSource.REAL_DEBRID) {
            processRealDebrid(fresh)
        } else if (DownloadSourcePolicy.canStartTorBoxDownload(fresh)) {
            processTorBox(fresh)
        } else {
            PendingResult.Skipped
        }
    }

    private suspend fun processTorBox(item: LibraryItemEntity): PendingResult {
        val token = tokenProvider.getToken().orEmpty()
        if (token.isBlank()) {
            markFailed(item, "Add your TorBox API key in Settings before downloading.")
            return PendingResult.Completed
        }

        val sourceType = TorBoxSourceType.fromSourceId(item.sourceId)
        val torrentResult = torBoxRepository.fetchRemoteItem(
            sourceType = sourceType,
            itemId = item.torBoxTorrentId,
            hash = TorBoxRepository.extractInfoHash(item.remoteUrl.orEmpty()),
        )
        val torrent = torrentResult.getOrNull()
        if (torrentResult.isFailure) {
            markWaiting(item, "TorBox is preparing this download. This will continue automatically.")
            return PendingResult.Waiting
        }
        if (torrent == null) {
            markWaiting(item, "TorBox is preparing this download. This will continue automatically.")
            return PendingResult.Waiting
        }

        return when (val readiness = torBoxRepository.readiness(torrent)) {
            is TorBoxReadiness.Failed -> {
                markFailed(item, readiness.reason)
                PendingResult.Completed
            }
            is TorBoxReadiness.Waiting -> {
                markWaiting(item.copy(torBoxTorrentId = torrent.id), readiness.status)
                PendingResult.Waiting
            }
            is TorBoxReadiness.Ready -> {
                when (val selection = DownloadContentSelectionPolicy.select(
                    requestedMediaType = item.mediaType,
                    files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                    selectedFileId = item.torBoxFileId,
                )) {
                    is DownloadContentSelection.Single -> readiness.files.firstOrNull { it.id == selection.fileId }
                        ?.let { downloadTorBoxFile(item, token, torrent.id, it, sourceType) }
                    is DownloadContentSelection.GroupedAudio -> downloadTorBoxAudioParts(
                        item,
                        token,
                        torrent.id,
                        readiness.files.filter { it.id in selection.fileIds },
                        sourceType,
                    )
                    is DownloadContentSelection.Choose -> markFailed(item, "Choose a compatible file to download.")
                    DownloadContentSelection.Incompatible -> markFailed(
                        item,
                        DownloadContentSelectionPolicy.mismatchMessage(item.mediaType),
                    )
                }
                PendingResult.Completed
            }
        }
    }

    private suspend fun processRealDebrid(item: LibraryItemEntity): PendingResult {
        val token = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).orEmpty()
        if (token.isBlank()) {
            markFailed(item, "Add your Real-Debrid API token in Settings before downloading.")
            return PendingResult.Completed
        }

        val torrentId = item.realDebridTorrentId
        if (torrentId.isNullOrBlank()) {
            val remote = item.remoteUrl
            if (!remote.isNullOrBlank()) {
                downloadDirectRealDebrid(item, remote)
            } else {
                markFailed(item, "Real-Debrid did not provide a torrent ID.")
            }
            return PendingResult.Completed
        }

        val torrentResult = realDebridRepository.fetchTorrent(torrentId)
        val torrent = torrentResult.getOrNull()
        if (torrentResult.isFailure || torrent == null) {
            markWaiting(item, "Real-Debrid is preparing this download. This will continue automatically.")
            return PendingResult.Waiting
        }

        return when (val readiness = realDebridRepository.readiness(torrent)) {
            is RealDebridReadiness.Failed -> {
                markFailed(item, readiness.reason)
                PendingResult.Completed
            }
            is RealDebridReadiness.Waiting -> {
                markWaiting(item, readiness.status)
                PendingResult.Waiting
            }
            is RealDebridReadiness.Ready -> {
                when (val selection = DownloadContentSelectionPolicy.select(
                    requestedMediaType = item.mediaType,
                    files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                    selectedFileId = item.realDebridFileId,
                )) {
                    is DownloadContentSelection.Single -> readiness.files.firstOrNull { it.id == selection.fileId }
                        ?.let { downloadRealDebridFile(item, torrent.id, it) }
                    is DownloadContentSelection.GroupedAudio -> downloadRealDebridAudioParts(
                        item,
                        torrent.id,
                        readiness.files.filter { it.id in selection.fileIds },
                    )
                    is DownloadContentSelection.Choose -> markFailed(item, "Choose a compatible file to download.")
                    DownloadContentSelection.Incompatible -> markFailed(
                        item,
                        DownloadContentSelectionPolicy.mismatchMessage(item.mediaType),
                    )
                }
                PendingResult.Completed
            }
        }
    }

    private suspend fun downloadTorBoxFile(
        item: LibraryItemEntity,
        token: String,
        torrentId: Int,
        file: TorBoxDownloadableFile,
        sourceType: TorBoxSourceType,
    ) {
        val downloading = item.copy(
            torBoxTorrentId = torrentId,
            torBoxFileId = file.id,
            mediaType = file.mediaType,
            format = file.format,
            fileSize = file.size,
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        if (!persistTransferSnapshot(downloading)) return
        startDownloadNotification(downloading)
        val resolved = torBoxRepository.resolveDownloadUrl(
            token = token,
            sourceType = sourceType,
            itemId = torrentId,
            fileId = file.id,
            remoteUrl = file.downloadUrl,
        ).getOrElse { error ->
            markFailed(downloading, error.message ?: "Failed to request download URL")
            return
        }
        appStorageDownloader.downloadToAppStorage(
            url = resolved.url,
            fileNameHint = file.name,
            bearerToken = token,
            transferIdentity = TransferIdentityPolicy.forItem(downloading, "TORBOX", file.id, sourceType.name),
        ) { progress ->
            notifyDownloadProgress(downloading, progress, file.size)
            throwIfHalted(downloading)
        }.fold(
            onSuccess = { path ->
                libraryRepository.update(
                    downloading.copy(
                        localFilePath = path,
                        remoteUrl = downloading.remoteUrl,
                        downloadStatus = DownloadStatus.DOWNLOADED,
                        downloadError = null,
                        retryCount = 0,
                    ),
                )
                completeDownloadNotification(downloading.id)
            },
            onFailure = { error ->
                handleTransferFailure(downloading, error) {
                    markFailed(downloading, error.message ?: "Failed to download file")
                }
            },
        )
    }

    private suspend fun downloadTorBoxAudioParts(
        item: LibraryItemEntity,
        token: String,
        torrentId: Int,
        files: List<TorBoxDownloadableFile>,
        sourceType: TorBoxSourceType,
    ) {
        val parts = files.toTorBoxDebridAudioParts(DebridAudioProvider.TORBOX)
        val savedParts = DebridAudioParts.decode(item.torBoxAudioParts)
        val initialState = MultipartDownloadResumePolicy.reconcile(
            remoteParts = parts,
            savedParts = savedParts,
            downloadsDirectory = appStorageDownloader.managedDownloadsDirectory,
        )
        val downloading = item.copy(
            torBoxTorrentId = torrentId,
            torBoxFileId = null,
            mediaType = MediaType.AUDIOBOOK,
            format = parts.distinctFormatOrUnknown(),
            fileSize = parts.sumOf { it.size },
            torBoxAudioParts = DebridAudioParts.encode(initialState.parts),
            localFilePath = null,
            localPartPaths = null,
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        if (!persistTransferSnapshot(downloading)) return
        startDownloadNotification(downloading)

        val downloadedParts = initialState.parts.toMutableList()
        initialState.parts.forEachIndexed { index, part ->
            if (MultipartDownloadResumePolicy.isValidManagedFile(part.localPath, appStorageDownloader.managedDownloadsDirectory)) {
                notifyDownloadProgress(
                    downloading,
                    ((index + 1f) / initialState.parts.size).coerceIn(0f, 1f),
                    downloading.fileSize,
                    discontinuous = true,
                )
                return@forEachIndexed
            }
                if (abortMultipartIfHalted(downloading, downloadedParts)) return
                val resolved = torBoxRepository.resolveDownloadUrl(
                    token = token,
                    sourceType = sourceType,
                    itemId = torrentId,
                    fileId = part.id,
                    remoteUrl = part.downloadUrl,
                ).getOrElse { error ->
                    val partial = downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts))
                    libraryRepository.update(partial)
                    markFailed(partial, error.message ?: "Failed to request TorBox download URL")
                    return
                }
                appStorageDownloader.downloadToAppStorage(
                    url = resolved.url,
                    fileNameHint = groupedPartFileName(downloading, index, part),
                    bearerToken = token,
                    transferIdentity = TransferIdentityPolicy.forItem(downloading, "TORBOX", part.id, sourceType.name),
                ) { progress ->
                    val overall = ((index + progress) / parts.size).coerceIn(0f, 1f)
                    notifyDownloadProgress(downloading, overall, downloading.fileSize)
                    throwIfHalted(downloading)
                }.fold(
                    onSuccess = { path ->
                        downloadedParts[index] = part.copy(downloadUrl = null, localPath = path)
                        if (!persistTransferSnapshot(
                                downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)),
                            )
                        ) {
                            return
                        }
                    },
                    onFailure = { error ->
                        handleTransferFailure(downloading, error, downloadedParts) {
                            // Keep valid completed parts and persist them for the next attempt.
                            val partial = downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts))
                            libraryRepository.update(partial)
                            markFailed(partial, error.message ?: "Failed to download file")
                        }
                        return
                    },
                )
        }
        markDownloadedParts(downloading, downloadedParts)
    }

    private suspend fun downloadRealDebridFile(
        item: LibraryItemEntity,
        torrentId: String,
        file: RealDebridDownloadableFile,
    ) {
        val downloading = item.copy(
            realDebridTorrentId = torrentId,
            realDebridFileId = file.id,
            mediaType = file.mediaType,
            format = file.format,
            fileSize = file.size,
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        if (!persistTransferSnapshot(downloading)) return
        startDownloadNotification(downloading)
        val resolved = realDebridRepository.resolveDownloadUrl(torrentId, file.id).getOrElse { error ->
            markFailed(downloading, error.message ?: "Failed to request Real-Debrid download URL")
            return
        }
        val resolvedFile = resolved.file ?: file
        val resolvedItem = downloading.copy(
            realDebridFileId = resolvedFile.id,
            mediaType = resolvedFile.mediaType,
            format = resolvedFile.format,
            fileSize = resolved.fileSize ?: resolvedFile.size,
        )
        if (!persistTransferSnapshot(resolvedItem)) return
        appStorageDownloader.downloadToAppStorage(
            url = resolved.downloadUrl,
            fileNameHint = resolved.fileName ?: resolvedFile.name,
            transferIdentity = TransferIdentityPolicy.forItem(resolvedItem, "REAL_DEBRID", resolvedFile.id),
        ) { progress ->
            notifyDownloadProgress(resolvedItem, progress, resolvedItem.fileSize)
            throwIfHalted(resolvedItem)
        }.fold(
            onSuccess = { path ->
                libraryRepository.update(
                    resolvedItem.copy(
                        localFilePath = path,
                        remoteUrl = null,
                        downloadStatus = DownloadStatus.DOWNLOADED,
                        downloadError = null,
                        retryCount = 0,
                    ),
                )
                completeDownloadNotification(resolvedItem.id)
            },
            onFailure = { error ->
                handleTransferFailure(resolvedItem, error) {
                    markFailed(resolvedItem, error.message ?: "Failed to download file")
                }
            },
        )
    }

    private suspend fun downloadRealDebridAudioParts(
        item: LibraryItemEntity,
        torrentId: String,
        files: List<RealDebridDownloadableFile>,
    ) {
        val parts = files.toRealDebridAudioParts(DebridAudioProvider.REAL_DEBRID)
        val savedParts = DebridAudioParts.decode(item.torBoxAudioParts)
        val initialState = MultipartDownloadResumePolicy.reconcile(
            remoteParts = parts,
            savedParts = savedParts,
            downloadsDirectory = appStorageDownloader.managedDownloadsDirectory,
        )
        val downloading = item.copy(
            realDebridTorrentId = torrentId,
            realDebridFileId = null,
            mediaType = MediaType.AUDIOBOOK,
            format = parts.distinctFormatOrUnknown(),
            fileSize = parts.sumOf { it.size },
            torBoxAudioParts = DebridAudioParts.encode(initialState.parts),
            localFilePath = null,
            localPartPaths = null,
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        if (!persistTransferSnapshot(downloading)) return
        startDownloadNotification(downloading)

        val downloadedParts = initialState.parts.toMutableList()
        downloadedParts.forEachIndexed { index, part ->
                if (abortMultipartIfHalted(downloading, downloadedParts)) return
                if (MultipartDownloadResumePolicy.isValidManagedFile(part.localPath, appStorageDownloader.managedDownloadsDirectory)) {
                    notifyDownloadProgress(
                        downloading,
                        ((index + 1f) / downloadedParts.size).coerceIn(0f, 1f),
                        downloading.fileSize,
                        discontinuous = true,
                    )
                    return@forEachIndexed
                }
                val file = files.firstOrNull { it.id == part.id } ?: files[index]
                val resolution = realDebridRepository.resolveGroupedAudioDownloadUrl(torrentId, file).getOrElse { error ->
                    markFailed(
                        downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)),
                        error.message ?: "Failed to request Real-Debrid download URL",
                    )
                    return
                }
                appStorageDownloader.downloadToAppStorage(
                    url = resolution.downloadUrl,
                    fileNameHint = resolution.fileName ?: groupedPartFileName(downloading, index, part),
                    transferIdentity = TransferIdentityPolicy.forItem(downloading, "REAL_DEBRID", part.id),
                ) { progress ->
                    val overall = ((index + progress) / downloadedParts.size).coerceIn(0f, 1f)
                    notifyDownloadProgress(downloading, overall, downloading.fileSize)
                    throwIfHalted(downloading)
                }.fold(
                    onSuccess = { path ->
                        downloadedParts[index] = part.copy(
                            downloadUrl = null,
                            localPath = path,
                            size = resolution.fileSize ?: part.size,
                        )
                        if (!persistTransferSnapshot(
                                downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)),
                            )
                        ) {
                            return
                        }
                    },
                    onFailure = { error ->
                        handleTransferFailure(downloading, error, downloadedParts) {
                            val partial = downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts))
                            libraryRepository.update(partial)
                            markFailed(partial, error.message ?: "Failed to download file")
                        }
                        return
                    },
                )
        }
        markDownloadedParts(downloading, downloadedParts)
    }

    private suspend fun downloadDirectRealDebrid(item: LibraryItemEntity, remote: String) {
        val downloading = item.copy(
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
            // The source link is supplied for this one-shot resolution only. Do not put it in
            // the durable row while Real-Debrid is unrestricting it.
            remoteUrl = null,
        )
        if (!persistTransferSnapshot(downloading)) return
        startDownloadNotification(downloading)
        val resolved = realDebridRepository.unrestrict(remote).getOrElse { error ->
            markFailed(downloading, error.message ?: "Failed to request Real-Debrid download URL")
            return
        }
        appStorageDownloader.downloadToAppStorage(
            url = resolved.downloadUrl,
            fileNameHint = resolved.fileName ?: directFileName(downloading),
            transferIdentity = TransferIdentityPolicy.forItem(downloading, "REAL_DEBRID_DIRECT", 0),
        ) { progress ->
            notifyDownloadProgress(downloading, progress, resolved.fileSize ?: downloading.fileSize)
            throwIfHalted(downloading)
        }.fold(
            onSuccess = { path ->
                libraryRepository.update(
                    downloading.copy(
                        localFilePath = path,
                        remoteUrl = null,
                        fileSize = resolved.fileSize ?: downloading.fileSize,
                        downloadStatus = DownloadStatus.DOWNLOADED,
                        downloadError = null,
                        retryCount = 0,
                    ),
                )
                completeDownloadNotification(downloading.id)
            },
            onFailure = { error ->
                handleTransferFailure(downloading, error) {
                    markFailed(downloading, error.message ?: "Failed to download file")
                }
            },
        )
    }

    private fun rollBackDownloadedParts(downloadedParts: Iterable<DebridAudioPart>) {
        appStorageDownloader.cleanUpCompletedDownloads(downloadedParts.mapNotNull { it.localPath })
    }

    private suspend fun abortMultipartIfHalted(
        item: LibraryItemEntity,
        downloadedParts: Iterable<DebridAudioPart>,
    ): Boolean {
        val halt = currentHalt(item)
        if (halt == DownloadTransferHalt.NONE) return false
        handleTransferFailure(item, CancellationException("Download ${halt.name.lowercase()}"), downloadedParts) {}
        return true
    }

    private suspend fun handleTransferFailure(
        item: LibraryItemEntity,
        error: Throwable,
        downloadedParts: Iterable<DebridAudioPart>? = null,
        onOtherFailure: suspend () -> Unit,
    ) {
        when (val halt = currentHalt(item)) {
            DownloadTransferHalt.CANCEL -> {
                if (DownloadQueueControlPolicy.shouldRollBackCompletedParts(halt)) {
                    downloadedParts?.let(::rollBackDownloadedParts)
                }
                markCancelled(item)
            }
            DownloadTransferHalt.PAUSE -> markPaused(item)
            DownloadTransferHalt.NONE -> {
                if (error is CancellationException) {
                    downloadedParts?.let(::rollBackDownloadedParts)
                    markCancelled(item)
                } else {
                    onOtherFailure()
                }
            }
        }
    }

    private suspend fun markDownloadedParts(item: LibraryItemEntity, downloadedParts: List<DebridAudioPart>) {
        val paths = downloadedParts.mapNotNull { it.localPath }
        libraryRepository.update(
            item.copy(
                localFilePath = paths.firstOrNull(),
                localPartPaths = DebridAudioParts.encodeLocalPaths(paths),
                torBoxAudioParts = DebridAudioParts.encode(downloadedParts),
                downloadStatus = DownloadStatus.DOWNLOADED,
                downloadError = null,
                retryCount = 0,
            ),
        )
        completeDownloadNotification(item.id)
    }

    private suspend fun persistTransferSnapshot(item: LibraryItemEntity): Boolean {
        when (currentHalt(item)) {
            DownloadTransferHalt.CANCEL -> {
                markCancelled(item)
                return false
            }
            DownloadTransferHalt.PAUSE -> {
                markPaused(item)
                return false
            }
            DownloadTransferHalt.NONE -> {
                libraryRepository.update(item)
                return true
            }
        }
    }

    private suspend fun markWaiting(item: LibraryItemEntity, message: String) {
        persistTransferSnapshot(
            item.copy(
                downloadStatus = DownloadStatus.WAITING,
                downloadError = message,
            ),
        )
    }

    private suspend fun markFailed(item: LibraryItemEntity, message: String) {
        val safeMessage = SensitiveDataRedactor.redactMessage(message).orEmpty()
        libraryRepository.update(
            item.copy(
                downloadStatus = DownloadStatus.FAILED,
                downloadError = safeMessage,
            ),
        )
        clearDownloadNotification(item.id)
    }

    private suspend fun markForegroundPromotionFailure(message: String) {
        val itemIds = inputData.getLong(KEY_ITEM_ID, 0L).takeIf { it > 0L }?.let(::listOf)
            ?: libraryRepository.getPendingDebridDownloads().map { it.id }
        itemIds.forEach { itemId ->
            libraryRepository.getById(itemId)?.let { item ->
                libraryRepository.update(
                    item.copy(
                        downloadStatus = DownloadStatus.FAILED,
                        downloadError = message,
                    ),
                )
            }
        }
    }

    private suspend fun markPaused(item: LibraryItemEntity) {
        val fresh = libraryRepository.getById(item.id) ?: item
        if (fresh.downloadCancellationRequested || libraryRepository.isDownloadCancellationRequested(fresh.id)) {
            markCancelled(fresh)
            return
        }
        libraryRepository.update(
            fresh.copy(
                downloadStatus = DownloadStatus.PAUSED,
                downloadError = "Paused",
                downloadCancellationRequested = false,
            ),
        )
        retainPausedNotification(fresh)
    }

    private suspend fun markCancelled(item: LibraryItemEntity) {
        discardPartialTransfers(item)
        libraryRepository.update(
            item.copy(
                downloadStatus = DownloadStatus.NONE,
                downloadError = "Cancelled",
                downloadCancellationRequested = true,
            ),
        )
        clearDownloadNotification(item.id)
    }

    private fun discardPartialTransfers(item: LibraryItemEntity) {
        TransferIdentityPolicy.forItem(item).forEach(appStorageDownloader::discardPartialForIdentity)
    }

    private fun startDownloadNotification(item: LibraryItemEntity) {
        activeStates[item.id] = DownloadProgressState(itemId = item.id, title = item.title)
        notifications.updateSummary(activeStates.getValue(item.id), force = true)
        speedTrackers[item.id] = DownloadProgressState.SpeedTracker()
        lastProgressNotifyAt.remove(item.id)
        notifyDownloadProgress(item, 0f, item.fileSize)
    }

    private fun notifyDownloadProgress(
        item: LibraryItemEntity,
        progress: Float,
        totalBytes: Long,
        discontinuous: Boolean = false,
    ) {
        val safeProgress = progress.coerceIn(0f, 1f)
        val knownTotal = totalBytes.takeIf { it > 0L } ?: item.fileSize.takeIf { it > 0L } ?: -1L
        val bytesRead = if (knownTotal > 0L) {
            (knownTotal * safeProgress).roundToLong().coerceIn(0L, knownTotal)
        } else {
            -1L
        }
        val tracker = speedTrackers.getOrPut(item.id) { DownloadProgressState.SpeedTracker() }
        // Crediting an already-finished part is an instant jump, not throughput.
        if (discontinuous) tracker.reset()
        val speed = tracker.addSample(bytesRead)
        val state = (activeStates[item.id] ?: DownloadProgressState(itemId = item.id, title = item.title)).copy(
            progress = safeProgress,
            bytesRead = bytesRead,
            totalBytes = knownTotal,
            speedBytesPerSec = speed,
            etaSeconds = tracker.etaSeconds(knownTotal, bytesRead),
        )
        activeStates[item.id] = state

        // Throttle item updates to avoid notification spam; always emit completion.
        val now = System.currentTimeMillis()
        val previous = lastProgressNotifyAt[item.id] ?: 0L
        if (safeProgress >= 1f || now - previous >= PROGRESS_NOTIFY_INTERVAL_MS) {
            lastProgressNotifyAt[item.id] = now
            notifications.notifyItem(state)
            // Persist on the same throttle so the UI has a durable percentage
            // without a database write per received chunk. Written blocking so
            // it stays ordered against the status writes that bracket it — an
            // async write could land after completion and revive a stale bar.
            runBlocking { libraryRepository.updateDownloadProgress(item.id, safeProgress) }
        }
        notifications.updateSummary(state)
    }

    private fun completeDownloadNotification(itemId: Long) {
        clearDownloadNotification(itemId)
    }

    private fun clearDownloadNotification(itemId: Long) {
        activeStates.remove(itemId)
        speedTrackers.remove(itemId)
        lastProgressNotifyAt.remove(itemId)
        // Every transfer ending — completed, failed, or cancelled — routes
        // through here, so this is the one place a stale bar can be retired.
        runBlocking { libraryRepository.updateDownloadProgress(itemId, 0f) }
        notifications.cancelItem(itemId)
    }

    private fun retainPausedNotification(item: LibraryItemEntity) {
        activeStates.remove(item.id)
        speedTrackers.remove(item.id)
        lastProgressNotifyAt.remove(item.id)
        notifications.notifyPaused(item)
    }

    private fun throwIfHalted(item: LibraryItemEntity) {
        when (currentHalt(item)) {
            DownloadTransferHalt.CANCEL -> throw CancellationException("Download cancelled")
            DownloadTransferHalt.PAUSE -> throw CancellationException("Download paused")
            DownloadTransferHalt.NONE -> Unit
        }
    }

    private fun currentHalt(item: LibraryItemEntity): DownloadTransferHalt =
        DownloadQueueControlPolicy.transferHalt(
            cancellationRequested = item.downloadCancellationRequested ||
                runBlocking { libraryRepository.isDownloadCancellationRequested(item.id) },
            status = runBlocking {
                libraryRepository.getById(item.id)?.downloadStatus ?: item.downloadStatus
            },
            workerStopped = isStopped,
        )

    private fun LibraryItemEntity.isDebridPending(): Boolean =
        downloadStatus in pendingStatuses &&
            (DownloadSourcePolicy.canStartTorBoxDownload(this) || DownloadSourcePolicy.canStartRealDebridDownload(this))

    private fun List<TorBoxDownloadableFile>.groupableTorBoxAudioFiles(): List<TorBoxDownloadableFile> =
        filter { it.mediaType == MediaType.AUDIOBOOK }
            .sortedWith(compareBy<TorBoxDownloadableFile> { DebridAudioParts.naturalSortKey(it.path ?: it.name) }.thenBy { it.id })

    private fun List<RealDebridDownloadableFile>.groupableRealDebridAudioFiles(): List<RealDebridDownloadableFile> =
        filter { it.mediaType == MediaType.AUDIOBOOK }
            .sortedWith(compareBy<RealDebridDownloadableFile> { DebridAudioParts.naturalSortKey(it.path ?: it.name) }.thenBy { it.id })

    private fun List<TorBoxDownloadableFile>.toTorBoxDebridAudioParts(provider: DebridAudioProvider): List<DebridAudioPart> =
        groupableTorBoxAudioFiles().map { file ->
            DebridAudioPart(
                id = file.id,
                displayName = file.name,
                path = file.path,
                size = file.size,
                format = file.format,
                downloadUrl = file.downloadUrl,
                provider = provider,
            )
        }

    private fun List<RealDebridDownloadableFile>.toRealDebridAudioParts(provider: DebridAudioProvider): List<DebridAudioPart> =
        groupableRealDebridAudioFiles().map { file -> file.toDebridAudioPart(provider) }

    private fun RealDebridDownloadableFile.toDebridAudioPart(provider: DebridAudioProvider): DebridAudioPart =
        DebridAudioPart(
            id = id,
            displayName = name,
            path = path,
            size = size,
            format = format,
            provider = provider,
        )

    private fun List<DebridAudioPart>.distinctFormatOrUnknown(): MediaFormat =
        map { it.format }.distinct().singleOrNull() ?: MediaFormat.UNKNOWN

    private fun directFileName(item: LibraryItemEntity): String {
        val title = item.title.ifBlank { item.sourceId.ifBlank { "download" } }
        val extension = when (item.format) {
            MediaFormat.EPUB -> ".epub"
            MediaFormat.PDF -> ".pdf"
            MediaFormat.MP3 -> ".mp3"
            MediaFormat.M4B -> ".m4b"
            MediaFormat.M4A -> ".m4a"
            MediaFormat.OGG -> ".ogg"
            MediaFormat.AAC -> ".aac"
            MediaFormat.FLAC -> ".flac"
            MediaFormat.MOBI -> ".mobi"
            MediaFormat.AZW3 -> ".azw3"
            MediaFormat.UNKNOWN -> ""
        }
        return if (extension.isNotBlank() && !title.endsWith(extension, ignoreCase = true)) {
            "$title$extension"
        } else {
            title
        }
    }

    private fun groupedPartFileName(item: LibraryItemEntity, index: Int, part: DebridAudioPart): String {
        val extension = part.displayName.substringAfterLast('.', missingDelimiterValue = "")
            .takeIf { it.isNotBlank() }
            ?.let { ".$it" }
            ?: when (part.format) {
                MediaFormat.MP3 -> ".mp3"
                MediaFormat.M4B -> ".m4b"
                MediaFormat.M4A -> ".m4a"
                MediaFormat.OGG -> ".ogg"
                MediaFormat.AAC -> ".aac"
                MediaFormat.FLAC -> ".flac"
                else -> ""
            }
        val partName = part.displayName.substringBeforeLast('.').ifBlank { "Part ${index + 1}" }
        return "${item.title} ${String.format(Locale.US, "%03d", index + 1)} $partName$extension"
    }

    private enum class PendingResult {
        Completed,
        Waiting,
        Skipped,
    }

    companion object {
        private const val WORK_NAME = "debrid_download_retry"
        private const val KEY_ITEM_ID = "item_id"
        private const val KEY_ERROR = "error"
        private const val PROGRESS_NOTIFY_INTERVAL_MS = 500L
        private val pendingStatuses = setOf(
            DownloadStatus.QUEUED,
            DownloadStatus.WAITING,
            DownloadStatus.READY,
            DownloadStatus.DOWNLOADING,
        )

        fun workName(itemId: Long): String = "$WORK_NAME:$itemId"

        fun enqueueItem(context: Context, itemId: Long, allowMobileDataDownloads: Boolean = false) {
            require(itemId > 0L)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (allowMobileDataDownloads) NetworkType.CONNECTED else NetworkType.UNMETERED,
                )
                .build()
            val request = OneTimeWorkRequestBuilder<DebridDownloadRetryWorker>()
                .setInputData(workDataOf(KEY_ITEM_ID to itemId))
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                workName(itemId),
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun enqueue(context: Context, allowMobileDataDownloads: Boolean = false) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (allowMobileDataDownloads) NetworkType.CONNECTED else NetworkType.UNMETERED,
                )
                .build()
            val request = OneTimeWorkRequestBuilder<DebridDownloadRetryWorker>()
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
