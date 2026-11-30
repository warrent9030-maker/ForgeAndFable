package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridCreateResult
import com.forgeandfable.data.repository.RealDebridDownloadableFile
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxCreateResult
import com.forgeandfable.data.repository.TorBoxDownloadableFile
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.download.DownloadProgressDisplay
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.LibrarySynopsisPolicy
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.DEBRID_STREAM_STILL_PREPARING
import com.forgeandfable.domain.player.DebridStreamPreparePolicy
import com.forgeandfable.domain.player.TORRENT_SOURCE_NEEDS_DOWNLOAD
import com.forgeandfable.security.SensitiveDataRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

// TorBox WebDL host resolution is asynchronous and commonly takes longer than a
// minute. Keep the foreground flow alive for two minutes before relying solely on
// WorkManager's durable exponential-backoff retry loop.
internal const val TORBOX_POLL_ATTEMPTS = 24
internal const val TORBOX_POLL_DELAY_MS = 5_000L
internal const val REAL_DEBRID_POLL_ATTEMPTS = 12
internal const val REAL_DEBRID_POLL_DELAY_MS = 5_000L

/** Download states that can be picked up again after an interruption. */
internal val resumableDownloadStatuses = setOf(
    DownloadStatus.QUEUED,
    DownloadStatus.WAITING,
    DownloadStatus.READY,
    DownloadStatus.DOWNLOADING,
)

internal const val DOWNLOAD_ALREADY_RUNNING_MESSAGE =
    "Download is already running\u2014give it a moment\u2026"

internal const val DOWNLOAD_QUEUED_MESSAGE = "Download queued"

/** Redact credentials in a provider error before it reaches UI or Room. */
internal fun providerActionError(error: Throwable?, fallback: String): String =
    SensitiveDataRedactor.redactMessage(error?.message)?.takeIf { it.isNotBlank() } ?: fallback

internal fun providerActionError(message: String): String =
    SensitiveDataRedactor.redactMessage(message)?.takeIf { it.isNotBlank() } ?: message

internal fun debridStreamFailureMessage(
    torBoxEnabled: Boolean,
    realDebridEnabled: Boolean,
): String = if (!torBoxEnabled && !realDebridEnabled) {
    TORRENT_SOURCE_NEEDS_DOWNLOAD
} else {
    DEBRID_STREAM_STILL_PREPARING
}

/**
 * Runs [block] while holding the per-item download lock. Returns false (and
 * does nothing) if the lock is already held, so a Retry tap made while the
 * background worker is mid-flight isn't silently swallowed.
 */
internal suspend fun runWithDownloadLock(itemId: Long, block: suspend () -> Unit): Boolean {
    if (!DebridDownloadLocks.tryAcquire(itemId)) return false
    try {
        block()
    } finally {
        DebridDownloadLocks.release(itemId)
    }
    return true
}

internal fun BookDetailUiState.withDownloadAlreadyRunning(): BookDetailUiState =
    copy(sourceActionError = null, sourceActionMessage = DOWNLOAD_ALREADY_RUNNING_MESSAGE)

internal fun itemClearedForStream(item: LibraryItemEntity): LibraryItemEntity? {
    if (!DebridStreamPreparePolicy.shouldClearReadyForStream(item.downloadStatus, item.localFilePath)) {
        return null
    }
    return item.copy(
        downloadStatus = DownloadStatus.NONE,
        downloadError = null,
    )
}

internal fun queuedTransferCopy(item: LibraryItemEntity, persistedId: Long): LibraryItemEntity =
    item.copy(
        id = persistedId,
        downloadStatus = DownloadStatus.QUEUED,
        downloadError = null,
        downloadCancellationRequested = false,
    )

internal fun BookDetailUiState.withQueuedTransfer(queued: LibraryItemEntity): BookDetailUiState =
    copy(
        item = item?.mergeDownloadState(queued),
        sourceAddingId = queued.sourceId,
        downloadProgress = null,
        sourceActionMessage = DOWNLOAD_QUEUED_MESSAGE,
        sourceActionError = null,
        pendingFiles = emptyList(),
        pendingLibraryItemId = null,
        pendingTorrentId = null,
    )

internal fun downloadObservationUnchanged(
    old: LibraryItemEntity,
    new: LibraryItemEntity,
): Boolean =
    old.downloadStatus == new.downloadStatus &&
        old.downloadProgress == new.downloadProgress &&
        old.downloadError == new.downloadError &&
        old.retryCount == new.retryCount &&
        old.downloadCancellationRequested == new.downloadCancellationRequested &&
        old.localFilePath == new.localFilePath &&
        old.localPartPaths == new.localPartPaths

internal fun applyObservedDownload(
    state: BookDetailUiState,
    stored: LibraryItemEntity,
): BookDetailUiState {
    val current = state.item ?: return state
    return state.copy(
        item = current.mergeDownloadState(stored),
        sourceActionMessage = state.sourceActionMessage.takeUnless { it == DOWNLOAD_QUEUED_MESSAGE },
        sourceAddingId = state.sourceAddingId.takeUnless {
            it == stored.sourceId && stored.downloadStatus in setOf(DownloadStatus.FAILED, DownloadStatus.DOWNLOADED, DownloadStatus.PAUSED, DownloadStatus.NONE)
        },
        downloadProgress = DownloadProgressDisplay.fractionOrNull(
            stored.downloadStatus,
            stored.downloadProgress,
        ),
    )
}

/** Submit a torrent to TorBox, surfacing failures on the shared UI state. */
internal suspend fun submitTorBoxTorrent(
    uiState: MutableStateFlow<BookDetailUiState>,
    torBoxRepository: TorBoxRepository,
    remote: String,
): TorBoxCreateResult? {
    val torrentResult = torBoxRepository.submitTorrent(remote)
    val createResult = torrentResult.getOrNull()
    if (torrentResult.isFailure || createResult == null) {
        uiState.update { it.copy(
            sourceAddingId = null,
            sourceActionError = providerActionError(
                torrentResult.exceptionOrNull(),
                "Failed to queue torrent on TorBox",
            ),
            sourceActionMessage = null,
        ) }
        return null
    }
    return createResult
}

/** Add a magnet to Real-Debrid, surfacing failures on the shared UI state. */
internal suspend fun submitRealDebridMagnet(
    uiState: MutableStateFlow<BookDetailUiState>,
    realDebridRepository: RealDebridRepository,
    remote: String,
): RealDebridCreateResult? {
    val result = realDebridRepository.addMagnet(remote)
    val createResult = result.getOrNull()
    if (result.isFailure || createResult == null) {
        uiState.update { it.copy(
            sourceAddingId = null,
            sourceActionError = providerActionError(
                result.exceptionOrNull(),
                "Failed to add magnet to Real-Debrid",
            ),
            sourceActionMessage = null,
        ) }
        return null
    }
    return createResult
}

/**
 * Build the item that gets persisted while a debrid transfer is prepared or
 * started, preferring the on-screen metadata and any previously saved row so a
 * download never clobbers a user-edited title or cover.
 */
internal suspend fun prepareLibraryItem(
    uiState: MutableStateFlow<BookDetailUiState>,
    libraryRepository: LibraryRepository,
    audibleRepository: AudibleRepository,
    target: LibraryItemEntity,
    remote: String,
    identitySourceOverride: ContentSource? = null,
    identitySourceIdOverride: String? = null,
): LibraryItemEntity {
    val sourceId = stableSourceId(target, remote)
    val lookupSource = identitySourceOverride ?: ContentSource.CUSTOM_SCRAPER
    val lookupSourceId = identitySourceIdOverride ?: sourceId
    val existing = libraryRepository.findBySource(lookupSource.name, lookupSourceId)
        ?: if (lookupSource != ContentSource.CUSTOM_SCRAPER) {
            libraryRepository.findBySource(ContentSource.CUSTOM_SCRAPER.name, sourceId)
        } else {
            null
        }
    val metadata = uiState.value.item
    val savedMetadata = metadata?.takeIf { it.id > 0L }
    val coverUrl = target.coverUrl
        ?: metadata?.coverUrl
        ?: audibleRepository.search(target.title, target.author, "us")
            .getOrNull()
            ?.firstOrNull()
            ?.coverUrl
    val description = LibrarySynopsisPolicy.preferForLibrary(metadata?.description, target.description)
    val baseItem = existing ?: savedMetadata ?: target
    val identitySource = identitySourceOverride
        ?: if (existing == null && savedMetadata != null) savedMetadata.source else ContentSource.CUSTOM_SCRAPER
    val identitySourceId = identitySourceIdOverride
        ?: if (existing == null && savedMetadata != null) {
            libraryIdentitySourceId(savedMetadata)
        } else {
            sourceId
        }

    return baseItem.copy(
        title = metadata?.title ?: target.title,
        author = metadata?.author ?: target.author,
        description = description,
        seriesName = metadata?.seriesName ?: target.seriesName,
        seriesNumber = metadata?.seriesNumber ?: target.seriesNumber,
        coverUrl = coverUrl,
        mediaType = target.mediaType,
        format = target.format,
        source = identitySource,
        sourceId = identitySourceId,
        fileSize = target.fileSize.takeIf { it > 0L } ?: baseItem.fileSize,
        remoteUrl = remote,
    )
}

internal suspend fun prepareRealDebridLibraryItem(
    uiState: MutableStateFlow<BookDetailUiState>,
    libraryRepository: LibraryRepository,
    audibleRepository: AudibleRepository,
    target: LibraryItemEntity,
    remote: String,
): LibraryItemEntity =
    prepareLibraryItem(uiState, libraryRepository, audibleRepository, target, remote).copy(
        realDebridTorrentId = target.realDebridTorrentId,
        realDebridFileId = target.realDebridFileId,
    )

/** Insert or update [item] by (source, sourceId), keeping the richer synopsis. */
internal suspend fun upsertLibraryItem(
    libraryRepository: LibraryRepository,
    item: LibraryItemEntity,
): Long {
    val existing = libraryRepository.findBySource(item.source.name, item.sourceId)
    val description = LibrarySynopsisPolicy.preferForLibrary(existing?.description, item.description)
    val toPersist = item.copy(description = description)
    return if (existing != null) {
        libraryRepository.update(toPersist.copy(id = existing.id))
        existing.id
    } else {
        libraryRepository.insert(toPersist.copy(id = 0L))
    }
}

private fun List<TorBoxDownloadableFile>.groupableTorBoxAudioFiles(): List<TorBoxDownloadableFile> =
    filter { it.mediaType == MediaType.AUDIOBOOK }
        .sortedWith(
            compareBy<TorBoxDownloadableFile> { DebridAudioParts.naturalSortKey(it.path ?: it.name) }
                .thenBy { it.id },
        )

private fun List<RealDebridDownloadableFile>.groupableRealDebridAudioFiles(): List<RealDebridDownloadableFile> =
    filter { it.mediaType == MediaType.AUDIOBOOK }
        .sortedWith(
            compareBy<RealDebridDownloadableFile> { DebridAudioParts.naturalSortKey(it.path ?: it.name) }
                .thenBy { it.id },
        )

internal fun List<TorBoxDownloadableFile>.toTorBoxDebridAudioParts(
    provider: DebridAudioProvider,
): List<DebridAudioPart> =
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

internal fun List<RealDebridDownloadableFile>.toRealDebridAudioParts(
    provider: DebridAudioProvider,
): List<DebridAudioPart> =
    groupableRealDebridAudioFiles().map { file -> file.toDebridAudioPart(provider) }

internal fun RealDebridDownloadableFile.toDebridAudioPart(
    provider: DebridAudioProvider,
): DebridAudioPart =
    DebridAudioPart(
        id = id,
        displayName = name,
        path = path,
        size = size,
        format = format,
        provider = provider,
    )

internal fun List<DebridAudioPart>.distinctFormatOrUnknown(): MediaFormat =
    map { it.format }.distinct().singleOrNull() ?: MediaFormat.UNKNOWN
