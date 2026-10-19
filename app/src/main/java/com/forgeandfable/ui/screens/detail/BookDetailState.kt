package com.forgeandfable.ui.screens.detail

import com.forgeandfable.BuildConfig
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.keepingSourceQuality
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.domain.metadata.ArtworkCandidate
import com.forgeandfable.domain.metadata.ArtworkCandidates
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.AudiobookPlaybackResult
import com.forgeandfable.domain.player.AudiobookStreamResult
import com.forgeandfable.domain.player.CachedDebridStreamPolicy
import com.forgeandfable.domain.player.DebridCacheAvailability
import com.forgeandfable.domain.player.PlayerChapter
import com.forgeandfable.domain.player.RemoteAudioUrlPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URI
import java.util.Locale

data class SourceResult(
    val scraperName: String,
    val items: List<LibraryItemEntity>,
    val error: String? = null,
    val isLoading: Boolean = false,
    /** True when the source returned no usable exact hit and title-only fallback was used. */
    val usedFallback: Boolean = false,
)

/**
 * Artwork the editor can offer for this book: whatever is on the item now,
 * followed by the covers the source search turned up, in the order they were
 * ranked. Recomputed as sources arrive, so the picker fills in while it is open.
 */
val BookDetailUiState.artworkCandidates: List<ArtworkCandidate>
    get() = ArtworkCandidates.build(
        currentUrl = item?.coverUrl,
        providerUrls = sources.flatMap { result ->
            result.items.mapNotNull { source ->
                source.coverUrl?.takeIf(String::isNotBlank)?.let { it to result.scraperName }
            }
        },
    )

enum class AudiobookPrimarySourceAction { STREAM, DOWNLOAD }
enum class AudiobookStreamFailureAction { RETRY_STREAM, DOWNLOAD_THIS_SOURCE, CHOOSE_ANOTHER_VERSION }

data class AudiobookSourceActions(
    val primaryAction: AudiobookPrimarySourceAction,
    val streamEnabled: Boolean,
    val downloadEnabled: Boolean,
)

object AudiobookSourceOperationIdentity {
    fun key(source: LibraryItemEntity): String {
        val durableId = when (source.source) {
            ContentSource.TORBOX -> source.torBoxTorrentId?.let { torrentId ->
                "torbox:$torrentId:${source.torBoxFileId ?: "all"}"
            }
            ContentSource.REAL_DEBRID -> source.realDebridTorrentId
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.let { torrentId -> "real_debrid:$torrentId:${source.realDebridFileId ?: "all"}" }
            else -> source.sourceId.trim().takeIf(String::isNotEmpty)?.let { "${source.source.name.lowercase()}:$it" }
        }
        return durableId ?: source.remoteUrl.normalizedOperationUrl()?.let { "url:$it" }
            ?: "item:${source.source.name.lowercase()}:${source.id}:${source.title.trim().lowercase()}"
    }

    private fun String?.normalizedOperationUrl(): String? = this
        ?.trim()
        ?.takeIf(String::isNotEmpty)
        ?.substringBefore('#')
        ?.let { raw ->
            runCatching {
                URI(raw).normalize().let { uri ->
                    URI(
                        uri.scheme?.lowercase(Locale.US),
                        uri.userInfo,
                        uri.host?.lowercase(Locale.US),
                        uri.port,
                        uri.path,
                        uri.query,
                        null,
                    ).toString()
                }
            }.getOrElse { raw.lowercase(Locale.US) }
        }
}

object AudiobookSourceActionPolicy {
    val failureActions = listOf(
        AudiobookStreamFailureAction.RETRY_STREAM,
        AudiobookStreamFailureAction.DOWNLOAD_THIS_SOURCE,
        AudiobookStreamFailureAction.CHOOSE_ANOTHER_VERSION,
    )

    fun resolve(
        preference: AudiobookDeliveryPreference,
        source: LibraryItemEntity,
        resolvingSourceId: String?,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
    ) = AudiobookSourceActions(
        primaryAction = if (preference == AudiobookDeliveryPreference.STREAM_FIRST) {
            AudiobookPrimarySourceAction.STREAM
        } else {
            AudiobookPrimarySourceAction.DOWNLOAD
        },
        streamEnabled = (
            isStreamEligible(source) ||
                CachedDebridStreamPolicy.canAttemptDebridStream(
                    source = source,
                    torBoxEnabled = torBoxEnabled,
                    realDebridEnabled = realDebridEnabled,
                )
            ) && resolvingSourceId != AudiobookSourceOperationIdentity.key(source),
        downloadEnabled = DownloadSourcePolicy.canStartDownload(source, torBoxEnabled, realDebridEnabled),
    )

    fun isStreamEligible(source: LibraryItemEntity): Boolean {
        if (source.mediaType != MediaType.AUDIOBOOK) return false
        return when (source.source) {
            ContentSource.TORBOX -> {
                source.torBoxTorrentId != null && (
                    source.torBoxFileId != null ||
                        DebridAudioParts.decode(source.torBoxAudioParts)
                            .any { it.provider == DebridAudioProvider.TORBOX }
                    )
            }
            ContentSource.REAL_DEBRID -> {
                !source.realDebridTorrentId.isNullOrBlank() && (
                    source.realDebridFileId != null ||
                        DebridAudioParts.decode(source.torBoxAudioParts)
                            .any { it.provider == DebridAudioProvider.REAL_DEBRID }
                    )
            }
            else -> RemoteAudioUrlPolicy.isAllowedForPlayback(source.remoteUrl, BuildConfig.DEBUG) &&
                source.format in streamableAudioFormats
        }
    }

    fun recommendedPlaybackCandidates(
        target: LibraryItemEntity?,
        sources: List<SourceResult>,
        torBoxEnabled: Boolean = false,
        realDebridEnabled: Boolean = false,
        cacheAvailability: DebridCacheAvailability = DebridCacheAvailability.EMPTY,
    ): List<LibraryItemEntity> = SourceRecommendationPolicy.rankedCandidates(
        target = target,
        sources = sources,
        torBoxEnabled = torBoxEnabled,
        realDebridEnabled = realDebridEnabled,
        cacheAvailability = cacheAvailability,
    )
        .map { it.second }
        .filter(::isStreamEligible)

    fun exactPlaybackSource(source: LibraryItemEntity): LibraryItemEntity = source

    private val streamableAudioFormats = setOf(
        MediaFormat.MP3,
        MediaFormat.M4B,
        MediaFormat.M4A,
        MediaFormat.OGG,
        MediaFormat.AAC,
        MediaFormat.FLAC,
    )
}

internal class LatestOwnedOperation<K, R>(
    private val scope: CoroutineScope,
    private val onStarted: (K) -> Unit,
    private val onSucceeded: (K, R) -> Unit,
    private val onFailed: (K, Throwable) -> Unit,
    private val onFinished: (K) -> Unit,
) {
    private var generation = 0L
    private var job: Job? = null

    fun launch(key: K, block: suspend () -> R) {
        val ownedGeneration = ++generation
        job?.cancel()
        job = scope.launch {
            onStarted(key)
            try {
                val result = block()
                if (ownedGeneration == generation) onSucceeded(key, result)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                if (ownedGeneration == generation) onFailed(key, error)
            } finally {
                if (ownedGeneration == generation) onFinished(key)
            }
        }
    }
}

internal class AudiobookSourceActionController(
    private val playDefault: suspend (LibraryItemEntity, List<LibraryItemEntity>, List<PlayerChapter>) -> AudiobookPlaybackResult,
    private val playExact: suspend (LibraryItemEntity, List<PlayerChapter>) -> AudiobookPlaybackResult,
    private val addSource: (LibraryItemEntity) -> Unit,
) {
    suspend fun playRecommended(
        item: LibraryItemEntity,
        rankedCandidates: List<LibraryItemEntity>,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ) = playDefault(item, rankedCandidates, chapterTitles)

    suspend fun playAlternate(
        source: LibraryItemEntity,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ) = playExact(source, chapterTitles)

    suspend fun retry(
        failedSource: LibraryItemEntity,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ) = playExact(failedSource, chapterTitles)

    fun download(source: LibraryItemEntity) = addSource(source)
}

data class BookDetailUiState(
    val item: LibraryItemEntity? = null,
    val isLoading: Boolean = true,
    val metadataEditForm: MetadataEditForm? = null,
    val metadataEditError: String? = null,
    val isSavingMetadata: Boolean = false,
    /**
     * Local covers imported while the editor has been open. Only the one the
     * user finally saves is kept; see `BookDetailMetadataEditor.pruneImportedArtwork`.
     */
    val metadataImportedArtwork: List<String> = emptyList(),
    val isImportingArtwork: Boolean = false,
    val sources: List<SourceResult> = emptyList(),
    val sourcesLoading: Boolean = false,
    val sourceQuery: String = "",
    /**
     * Set when the source search was skipped because this book already plays
     * from a settled source; null once the user asks for the other sources.
     */
    val settledSource: SettledSourceReason? = null,
    val sourceAddingId: String? = null,
    val pendingFiles: List<DebridDownloadableFile> = emptyList(),
    val pendingLibraryItemId: Long? = null,
    val pendingTorrentId: String? = null,
    val downloadProgress: Float? = null,
    val sourceActionMessage: String? = null,
    val sourceActionError: String? = null,
    val streamResolvingSourceId: String? = null,
    val failedStreamSource: LibraryItemEntity? = null,
    /**
     * Epoch millis a debrid stream preparation started, or null when none is in
     * flight. Drives the elapsed time next to the waiting message, so a wait
     * that can run for minutes visibly moves instead of looking hung.
     */
    val streamPrepareStartedAt: Long? = null,
    /**
     * Row the in-flight preparation was written to. Not necessarily [item]: the
     * user usually streams a *source candidate*, so cancelling has to target the
     * row preparation actually touched rather than the book on screen.
     */
    val streamPrepareItemId: Long? = null,
    /**
     * Row id that stream preparation inserted, if it inserted one. Only this row
     * may be deleted when a preparation is abandoned; a row the user saved
     * themselves is never ours to remove.
     */
    val streamPrepareInsertedItemId: Long? = null,
    /**
     * True while the current stream resolution can still be called off. False
     * once it has been handed to the background worker, where cancelling would
     * throw away provider progress rather than save the user anything.
     */
    val canCancelStreamResolution: Boolean = false,
    /** Live provider cache answers for the magnets on screen; see [DebridCacheAvailability]. */
    val cacheAvailability: DebridCacheAvailability = DebridCacheAvailability.EMPTY,
    /** True while the cache probe is still filling [cacheAvailability] in. */
    val isProbingCache: Boolean = false,
    /** Whether a pending file choice should play the file or download it. */
    val pendingFileChoiceIntent: PendingFileChoiceIntent = PendingFileChoiceIntent.DOWNLOAD,
    val globalDeliveryPreference: AudiobookDeliveryPreference = AudiobookDeliveryPreference.STREAM_FIRST,
    val deliveryOverride: AudiobookDeliveryPreference? = null,
    val torBoxEnabled: Boolean = true,
    val realDebridEnabled: Boolean = false,
    /** Persisted chapter count for the loaded audiobook; 0 if none detected. */
    val chapterCount: Int = 0,
    /** Saved listening/reading position, 0f..1f; null when never opened. */
    val readingProgress: Float? = null,
    val isCompleted: Boolean = false,
    val pendingDownloadConfirmation: LibraryItemEntity? = null,
    val pendingDownloadIsRetry: Boolean = false,
    /** Other editions of this work whose position is kept in step with this one. */
    val linkedEditions: List<LinkedEdition> = emptyList(),
    /** Unlinked items of the opposite media type, offered when the link picker is open. */
    val editionCandidates: List<LibraryItemEntity> = emptyList(),
    val isEditionPickerOpen: Boolean = false,
)

/** A linked edition plus the position it currently resumes at. */
data class LinkedEdition(
    val item: LibraryItemEntity,
    val progress: Float,
)

enum class DownloadProvider { TORBOX, REAL_DEBRID }

/**
 * What to do with the file the user picks from the multi-file chooser.
 *
 * The chooser used to be reachable only from the download path, so a
 * multi-file torrent simply failed to stream. Streaming reuses the same picker
 * and only differs in what happens after the pick.
 */
enum class PendingFileChoiceIntent { DOWNLOAD, STREAM }

data class DebridDownloadableFile(
    val provider: DownloadProvider,
    val id: Int,
    val name: String,
    val path: String? = null,
    val size: Long = 0L,
    val mediaType: MediaType,
    val format: MediaFormat,
    val downloadUrl: String? = null,
    val linkIndex: Int? = null,
)

internal data class ParsedTorBoxSourceId(
    val itemId: Int,
    val fileId: Int?,
)

/**
 * Merge the download-owned fields of [download] into this item. Deliberately
 * leaves title/author/cover alone so an in-flight metadata edit isn't clobbered
 * by a progress tick.
 */
internal fun LibraryItemEntity.mergeDownloadState(download: LibraryItemEntity): LibraryItemEntity =
    copy(
        id = if (id > 0) id else download.id,
        coverUrl = coverUrl ?: download.coverUrl,
        remoteUrl = download.remoteUrl,
        localFilePath = download.localFilePath,
        localPartPaths = download.localPartPaths,
        torBoxAudioParts = download.torBoxAudioParts,
        torBoxTorrentId = download.torBoxTorrentId,
        torBoxFileId = download.torBoxFileId,
        realDebridTorrentId = download.realDebridTorrentId,
        realDebridFileId = download.realDebridFileId,
        downloadStatus = download.downloadStatus,
        downloadError = download.downloadError,
        downloadProgress = download.downloadProgress,
        retryCount = download.retryCount,
        downloadCancellationRequested = download.downloadCancellationRequested,
    ).keepingSourceQuality(this)

/** Stable library identity for an item, falling back to remote URL or name hash. */
internal fun libraryIdentitySourceId(item: LibraryItemEntity): String =
    item.sourceId.ifBlank {
        item.remoteUrl?.takeIf { it.isNotBlank() }?.hashCode()?.toString()
            ?: listOf(item.source.name, item.title, item.author)
                .joinToString(":")
                .normalizedSearchText()
                .hashCode()
                .toString()
    }

internal fun stableSourceId(target: LibraryItemEntity, remote: String): String =
    target.sourceId.ifBlank { remote.hashCode().toString() }

internal fun String.normalizedSearchText(): String =
    lowercase()
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()
        .replace(Regex("""\s+"""), " ")

/**
 * Reflect [savedItem]'s download state onto any source card that matches it by
 * remote URL or source id, so the panel and the source list agree.
 */
internal fun markMatchingSource(
    uiState: MutableStateFlow<BookDetailUiState>,
    savedItem: LibraryItemEntity,
) {
    uiState.update { state ->
        state.copy(
            sources = state.sources.map { sourceResult ->
                sourceResult.copy(
                    items = sourceResult.items.map { sourceItem ->
                        val sameRemote = !sourceItem.remoteUrl.isNullOrBlank() &&
                            sourceItem.remoteUrl == savedItem.remoteUrl
                        val sameSourceId = sourceItem.sourceId.isNotBlank() &&
                            sourceItem.sourceId == savedItem.sourceId
                        if (sameRemote || sameSourceId) {
                            sourceItem.copy(
                                id = savedItem.id,
                                torBoxTorrentId = savedItem.torBoxTorrentId,
                                torBoxFileId = savedItem.torBoxFileId,
                                realDebridTorrentId = savedItem.realDebridTorrentId,
                                realDebridFileId = savedItem.realDebridFileId,
                                downloadStatus = savedItem.downloadStatus,
                                downloadError = savedItem.downloadError,
                                localFilePath = savedItem.localFilePath,
                                localPartPaths = savedItem.localPartPaths,
                                torBoxAudioParts = savedItem.torBoxAudioParts,
                            )
                        } else {
                            sourceItem
                        }
                    },
                )
            },
        )
    }
}
