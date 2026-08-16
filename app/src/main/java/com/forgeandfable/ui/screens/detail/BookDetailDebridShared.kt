package com.forgeandfable.ui.screens.detail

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
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.LibrarySynopsisPolicy
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.flow.MutableStateFlow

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

/** Submit a torrent to TorBox, surfacing failures on the shared UI state. */
internal suspend fun submitTorBoxTorrent(
    uiState: MutableStateFlow<BookDetailUiState>,
    torBoxRepository: TorBoxRepository,
    remote: String,
): TorBoxCreateResult? {
    val torrentResult = torBoxRepository.submitTorrent(remote)
    val createResult = torrentResult.getOrNull()
    if (torrentResult.isFailure || createResult == null) {
        val error = torrentResult.exceptionOrNull()
        uiState.value = uiState.value.copy(
            sourceAddingId = null,
            sourceActionError = error?.message ?: "Failed to queue torrent on TorBox",
            sourceActionMessage = null,
        )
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
        uiState.value = uiState.value.copy(
            sourceAddingId = null,
            sourceActionError = result.exceptionOrNull()?.message ?: "Failed to add magnet to Real-Debrid",
            sourceActionMessage = null,
        )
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
