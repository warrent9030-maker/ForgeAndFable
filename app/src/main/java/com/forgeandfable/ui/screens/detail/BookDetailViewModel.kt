package com.forgeandfable.ui.screens.detail

import com.forgeandfable.BuildConfig
import android.content.Context
import android.net.Uri
import com.forgeandfable.data.storage.ArtworkStore
import com.forgeandfable.domain.metadata.ArtworkCandidate
import com.forgeandfable.domain.metadata.ArtworkCandidates
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.download.AutoDownloadPolicy
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.data.download.DownloadContentCandidate
import com.forgeandfable.data.download.DownloadContentSelection
import com.forgeandfable.data.download.DownloadContentSelectionPolicy
import com.forgeandfable.data.download.DownloadNetworkPolicy
import com.forgeandfable.data.download.MultipartDownloadResumePolicy
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.ChapterRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridCreateResult
import com.forgeandfable.data.repository.RealDebridDownloadableFile
import com.forgeandfable.data.repository.RealDebridReadiness
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxCreateResult
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.TorBoxDownloadableFile
import com.forgeandfable.data.repository.TorBoxAudioPart
import com.forgeandfable.data.repository.TorBoxAudioParts
import com.forgeandfable.data.repository.TorBoxReadiness
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.LibrarySynopsisPolicy
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.RealDebridSourceIdentity
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.model.TorBoxSourceIdentity
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.download.DownloadProgressDisplay
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.RemoteAudioUrlPolicy
import com.forgeandfable.domain.player.AudiobookDeliveryPreferenceResolver
import com.forgeandfable.domain.player.AudiobookPlaybackCoordinator
import com.forgeandfable.domain.player.AudiobookPlaybackResult
import com.forgeandfable.domain.player.AudiobookStreamResult
import com.forgeandfable.domain.player.CachedDebridStreamPolicy
import com.forgeandfable.domain.player.DEBRID_STREAM_STILL_PREPARING
import com.forgeandfable.domain.player.DebridCacheHints
import com.forgeandfable.domain.player.DebridCacheProvider
import com.forgeandfable.domain.player.DebridStreamPreparePolicy
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlayerChapter
import com.forgeandfable.domain.player.TORRENT_SOURCE_NEEDS_DOWNLOAD
import com.forgeandfable.domain.player.toUserMessage
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.domain.search.isCurrentSearch
import com.forgeandfable.domain.search.rethrowIfCancelled
import com.forgeandfable.ui.screens.settings.DebridDownloadProviderSelection
import androidx.work.WorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import java.util.Locale
import javax.inject.Inject

data class SourceResult(
    val scraperName: String,
    val items: List<LibraryItemEntity>,
    val error: String? = null,
    val isLoading: Boolean = false,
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
    ): List<LibraryItemEntity> = SourceRecommendationPolicy.rankedCandidates(
        target = target,
        sources = sources,
        torBoxEnabled = torBoxEnabled,
        realDebridEnabled = realDebridEnabled,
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
     * user finally saves is kept; see `BookDetailViewModel.pruneImportedArtwork`.
     */
    val metadataImportedArtwork: List<String> = emptyList(),
    val isImportingArtwork: Boolean = false,
    val sources: List<SourceResult> = emptyList(),
    val sourcesLoading: Boolean = false,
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

private data class ParsedTorBoxSourceId(
    val itemId: Int,
    val fileId: Int?,
)

@HiltViewModel
class BookDetailViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val scraperConfigRepository: ScraperConfigRepository,
    private val scraperEngine: ScraperEngine,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
    private val audibleRepository: AudibleRepository,
    private val tokenProvider: TokenProvider,
    private val userSettingsDao: UserSettingsDao,
    private val appStorageDownloader: AppStorageDownloader,
    private val downloadNetworkPolicy: DownloadNetworkPolicy,
    private val playerManager: ForgePlayerManager,
    private val audiobookPlaybackCoordinator: AudiobookPlaybackCoordinator,
    private val chapterRepository: ChapterRepository,
    private val selectedItemHolder: SelectedItemHolder,
    private val snackbarController: SnackbarController,
    private val artworkStore: ArtworkStore,
    @ApplicationContext
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookDetailUiState())
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()
    val playbackState = playerManager.playbackState
    private val autoResumingItemIds = mutableSetOf<Long>()
    private var streamJob: Job? = null
    private var streamGeneration = 0L
    private var overrideWriteJob: Job? = null

    /** Held so a re-load doesn't stack a second collector on the same row. */
    private var downloadStateJob: Job? = null
    private var progressJob: Job? = null
    private var linkedEditionsJob: Job? = null
    private var sourceSearchJob: Job? = null
    private var sourceSearchGeneration = 0L

    /**
     * Row id of the item currently on screen, or null while the screen is showing
     * a search result that has not been saved to the library yet. Edition links
     * are rows pointing at rows, so they can only be offered once there is one.
     */
    private var loadedItemId: Long? = null
    private var overrideWriteGeneration = 0L

    init {
        audiobookPlaybackCoordinator.initialize()
    }

    val effectiveDeliveryPreference: AudiobookDeliveryPreference
        get() = AudiobookDeliveryPreferenceResolver.resolve(
            global = _uiState.value.globalDeliveryPreference,
            override = _uiState.value.deliveryOverride,
        )
    private var pendingDownloadProceed: (suspend () -> Unit)? = null

    /**
     * Load an existing library item by ID, then search active scrapers
     * for sources matching this book.
     */
    fun loadItem(itemId: Long) {
        viewModelScope.launch {
            val settings = userSettingsDao.get()
            val (torBoxEnabled, realDebridEnabled) = DebridDownloadProviderSelection.normalize(
                torBoxEnabled = settings?.torBoxEnabled == true,
                realDebridEnabled = settings?.realDebridEnabled == true,
            )
            val globalDeliveryPreference = AudiobookDeliveryPreference.fromStorage(
                settings?.audiobookDeliveryPreference,
            )
            _uiState.value = BookDetailUiState(
                isLoading = true,
                globalDeliveryPreference = globalDeliveryPreference,
                torBoxEnabled = torBoxEnabled,
                realDebridEnabled = realDebridEnabled,
            )

            // 1. Try loading from library (it's a saved item)
            val item = libraryRepository.getById(itemId)
            if (item != null) {
                val mediaFilter = selectedItemHolder.searchMediaFilter
                selectedItemHolder.searchMediaFilter = null // consume
                val targetMediaType = parseTargetMediaType(mediaFilter) ?: item.mediaType
                _uiState.value = _uiState.value.copy(
                    item = item,
                    isLoading = false,
                    deliveryOverride = parseDeliveryOverride(item.audiobookDeliveryOverride),
                )
                loadedItemId = item.id
                observeChapterCount(item.id)
                observeDownloadState(item.id)
                observeReadingProgress(item.id)
                observeLinkedEditions(item.id)
                autoResumeDownload(item, manual = false)
                startSourceSearch(item, targetMediaType)
                return@launch
            }

            // 2. Fall back to the shared holder (search result, not yet in library)
            val pendingItem = selectedItemHolder.item
            if (pendingItem != null) {
                selectedItemHolder.item = null // consume
                val mediaFilter = selectedItemHolder.searchMediaFilter
                selectedItemHolder.searchMediaFilter = null // consume
                val targetMediaType = parseTargetMediaType(mediaFilter) ?: pendingItem.mediaType
                val savedPendingItem = findSavedLibraryItem(pendingItem)
                _uiState.value = _uiState.value.copy(
                    item = savedPendingItem ?: pendingItem,
                    isLoading = false,
                    deliveryOverride = parseDeliveryOverride(
                        (savedPendingItem ?: pendingItem).audiobookDeliveryOverride,
                    ),
                )
                if (savedPendingItem != null) {
                    loadedItemId = savedPendingItem.id
                    observeChapterCount(savedPendingItem.id)
                    observeDownloadState(savedPendingItem.id)
                    observeReadingProgress(savedPendingItem.id)
                    observeLinkedEditions(savedPendingItem.id)
                    autoResumeDownload(savedPendingItem, manual = false)
                }
                startSourceSearch(savedPendingItem ?: pendingItem, targetMediaType)
                return@launch
            }

            // 3. Nothing found
            _uiState.value = _uiState.value.copy(isLoading = false)
        }
    }

    private fun parseTargetMediaType(filterName: String?): MediaType? = when (filterName) {
        "AUDIOBOOKS" -> MediaType.AUDIOBOOK
        "EBOOKS" -> MediaType.EBOOK
        else -> null
    }

    private fun parseDeliveryOverride(value: String?): AudiobookDeliveryPreference? =
        AudiobookDeliveryPreference.entries.firstOrNull { it.storageValue == value }

    /**
     * Search only when this book has not settled on a source already. A
     * downloaded copy, or a stream the user already started, is the answer the
     * search would be asked for, so the providers are left alone until the user
     * asks for other versions through [findOtherSources].
     */
    private fun startSourceSearch(
        item: LibraryItemEntity,
        targetMediaType: MediaType = item.mediaType,
    ) {
        beginSourceSearch { generation ->
            val settled = SettledSourcePolicy.reason(item)
            if (settled != null) {
                if (!isCurrentSearch(generation, sourceSearchGeneration)) return@beginSourceSearch
                _uiState.value = _uiState.value.copy(
                    sources = emptyList(),
                    sourcesLoading = false,
                    settledSource = settled,
                )
                return@beginSourceSearch
            }
            searchSources(item, targetMediaType, generation)
        }
    }

    private fun beginSourceSearch(block: suspend (generation: Long) -> Unit) {
        sourceSearchJob?.cancel()
        val generation = ++sourceSearchGeneration
        sourceSearchJob = viewModelScope.launch {
            block(generation)
        }
    }

    /**
     * Run all active scrapers against this book's title + author
     * to populate the Sources section. Each scraper publishes its own row as
     * soon as it finishes so a slow provider does not hide the others.
     */
    private suspend fun searchSources(
        item: LibraryItemEntity,
        targetMediaType: MediaType = item.mediaType,
        generation: Long,
    ) {
        if (!isCurrentSearch(generation, sourceSearchGeneration)) return
        _uiState.value = _uiState.value.copy(
            sources = emptyList(),
            sourcesLoading = true,
            settledSource = null,
        )
        val activeScrapers = scraperConfigRepository.observeActive().first()
        if (!isCurrentSearch(generation, sourceSearchGeneration)) return
        _uiState.value = _uiState.value.copy(
            sources = SourceSearchProgress.placeholders(activeScrapers.map { it.name }),
            sourcesLoading = activeScrapers.isNotEmpty(),
            settledSource = null,
        )
        if (activeScrapers.isEmpty()) return

        val query = listOfNotNull(
            item.title,
            item.author.takeIf { it.isNotBlank() },
        ).joinToString(" ")

        coroutineScope {
            activeScrapers.forEach { scraper ->
                launch {
                    val result = withTimeoutOrNull(SCRAPER_SEARCH_TIMEOUT_MS) {
                        scraperEngine.search(scraper, query)
                    }
                    result?.rethrowIfCancelled()
                    if (!isCurrentSearch(generation, sourceSearchGeneration)) return@launch
                    val sourceResult = result?.fold(
                        onSuccess = { items ->
                            val filtered = items.filter { it.mediaType == targetMediaType }
                            SourceResult(
                                scraperName = scraper.name,
                                items = SourceTrustMapper.collapseDuplicates(filtered)
                                    .sortedWith(sourceItemComparator(item)),
                            )
                        },
                        onFailure = { error ->
                            val presented = SourceErrorPresenter.present(error.message)
                            SourceResult(
                                scraperName = scraper.name,
                                items = emptyList(),
                                error = presented.message,
                            )
                        },
                    ) ?: SourceResult(
                        scraperName = scraper.name,
                        items = emptyList(),
                        error = "Search timed out. Try again later.",
                    )
                    val hydrated = sourceResult.copy(
                        items = sourceResult.items.map { sourceItem ->
                            hydrateSourceItem(sourceItem)
                        },
                        isLoading = false,
                    )
                    if (!isCurrentSearch(generation, sourceSearchGeneration)) return@launch
                    _uiState.update { state ->
                        val sources = SourceSearchProgress.complete(state.sources, hydrated)
                        state.copy(
                            sources = sources,
                            sourcesLoading = SourceSearchProgress.isSearching(sources),
                        )
                    }
                }
            }
        }
        if (!isCurrentSearch(generation, sourceSearchGeneration)) return
        autoResumeDownloads(_uiState.value.sources)
        viewModelScope.launch(Dispatchers.IO) {
            if (!isCurrentSearch(generation, sourceSearchGeneration)) return@launch
            enrichCoverArt(_uiState.value.sources)
        }
    }

    fun retrySourceSearch() {
        val item = _uiState.value.item ?: return
        beginSourceSearch { generation ->
            searchSources(item, generation = generation)
        }
    }

    /**
     * Run the search that opening a settled book skipped, for when the
     * settled source is not the one the user wants after all.
     */
    fun findOtherSources() {
        retrySourceSearch()
    }

    fun playDownloadedItem() {
        streamRecommended()
    }

    fun streamRecommended() {
        val state = _uiState.value
        val item = state.item ?: return
        if (item.mediaType != MediaType.AUDIOBOOK) return

        // No source list to rank because the search was skipped: the row itself
        // holds the settled source, and the coordinator already prefers a local
        // copy over the stream handle attached to it.
        if (state.settledSource != null && state.sources.isEmpty()) {
            runStream(AudiobookSourceOperationIdentity.key(item)) {
                val streamItem = clearReadyStatusForStream(item)
                val chapterTitles = audibleRepository.fetchChaptersForItem(streamItem)
                audiobookPlaybackCoordinator.playDefault(streamItem, emptyList(), chapterTitles)
            }
            return
        }

        val candidates = AudiobookSourceActionPolicy.recommendedPlaybackCandidates(
            target = item,
            sources = state.sources,
            torBoxEnabled = state.torBoxEnabled,
            realDebridEnabled = state.realDebridEnabled,
        )
        if (candidates.isNotEmpty()) {
            val resolvingKey = AudiobookSourceOperationIdentity.key(candidates.first())
            runStream(resolvingKey) {
                val streamItem = clearReadyStatusForStream(item)
                val streamCandidates = candidates.map { candidate ->
                    if (candidate.id == streamItem.id) streamItem else candidate
                }
                val chapterTitles = audibleRepository.fetchChaptersForItem(streamItem)
                audiobookPlaybackCoordinator.playDefault(streamItem, streamCandidates, chapterTitles)
            }
            return
        }

        val downloadable = SourceRecommendationPolicy.recommend(
            target = item,
            sources = state.sources,
            torBoxEnabled = state.torBoxEnabled,
            realDebridEnabled = state.realDebridEnabled,
        )?.candidate
        if (downloadable == null) {
            _uiState.value = state.copy(
                streamResolvingSourceId = null,
                failedStreamSource = item,
                sourceActionError = AudiobookStreamResult.NoPlayableAudio.toUserMessage(),
            )
            return
        }

        val resolvingKey = AudiobookSourceOperationIdentity.key(downloadable)
        runStream(resolvingKey) {
            val chapterTitles = audibleRepository.fetchChaptersForItem(item)
            val prepared = prepareMagnetForDebridStream(downloadable)
            if (prepared != null) {
                audiobookPlaybackCoordinator.playExact(clearReadyStatusForStream(prepared), chapterTitles)
            } else {
                AudiobookPlaybackResult.Failed(
                    AudiobookStreamResult.ResolutionFailed(
                        debridStreamFailureMessage(downloadable),
                    ),
                )
            }
        }
    }

    fun streamSource(source: LibraryItemEntity) {
        if (source.mediaType != MediaType.AUDIOBOOK) return
        val exact = AudiobookSourceActionPolicy.exactPlaybackSource(source)
        if (AudiobookSourceActionPolicy.isStreamEligible(exact)) {
            runStream(AudiobookSourceOperationIdentity.key(exact)) {
                val streamItem = clearReadyStatusForStream(exact)
                val chapterTitles = audibleRepository.fetchChaptersForItem(_uiState.value.item ?: streamItem)
                audiobookPlaybackCoordinator.playExact(streamItem, chapterTitles)
            }
            return
        }

        runStream(AudiobookSourceOperationIdentity.key(exact)) {
            val chapterTitles = audibleRepository.fetchChaptersForItem(_uiState.value.item ?: exact)
            val prepared = prepareMagnetForDebridStream(exact)
            if (prepared != null) {
                audiobookPlaybackCoordinator.playExact(clearReadyStatusForStream(prepared), chapterTitles)
            } else {
                AudiobookPlaybackResult.Failed(
                    AudiobookStreamResult.ResolutionFailed(
                        if (DownloadSourcePolicy.isMagnetUrl(exact.remoteUrl)) {
                            debridStreamFailureMessage(exact)
                        } else {
                            "This source cannot be streamed. Use Add & Download instead."
                        },
                    ),
                )
            }
        }
    }

    fun downloadSource(source: LibraryItemEntity) {
        addSource(source)
    }

    fun retryFailedStream() {
        val state = _uiState.value
        val failed = state.failedStreamSource ?: return
        if (
            AudiobookSourceActionPolicy.isStreamEligible(failed) ||
            CachedDebridStreamPolicy.canAttemptDebridStream(
                source = failed,
                torBoxEnabled = state.torBoxEnabled,
                realDebridEnabled = state.realDebridEnabled,
            )
        ) {
            streamSource(failed)
            return
        }
        downloadSource(failed)
    }

    fun setDeliveryOverride(value: AudiobookDeliveryPreference?) {
        val item = _uiState.value.item ?: return
        val previousValue = _uiState.value.deliveryOverride
        val updatedItem = item.copy(audiobookDeliveryOverride = value?.storageValue)
        _uiState.value = _uiState.value.copy(
            item = updatedItem,
            deliveryOverride = value,
            sourceActionError = null,
        )
        if (item.id <= 0L) return

        val generation = ++overrideWriteGeneration
        overrideWriteJob?.cancel()
        overrideWriteJob = viewModelScope.launch {
            try {
                libraryRepository.updateAudiobookDeliveryOverride(item.id, value?.storageValue)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (generation == overrideWriteGeneration) {
                    _uiState.value = _uiState.value.copy(
                        item = item.copy(audiobookDeliveryOverride = previousValue?.storageValue),
                        deliveryOverride = previousValue,
                        sourceActionError = "Unable to save audiobook delivery preference. Try again.",
                    )
                }
            }
        }
    }

    private fun runStream(
        operationKey: String,
        play: suspend () -> AudiobookPlaybackResult,
    ) {
        val generation = ++streamGeneration
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                streamResolvingSourceId = operationKey,
                failedStreamSource = null,
                sourceActionError = null,
            )
            try {
                when (val result = play()) {
                    AudiobookPlaybackResult.Started -> if (generation == streamGeneration) {
                        _uiState.value = _uiState.value.copy(
                            sourceActionMessage = null,
                            sourceActionError = null,
                            failedStreamSource = null,
                        )
                    }
                    is AudiobookPlaybackResult.DownloadRequired -> if (generation == streamGeneration) {
                        _uiState.value = _uiState.value.copy(
                            failedStreamSource = result.source,
                            sourceActionMessage = null,
                            sourceActionError = "This audiobook is set to download/local first. Download it or choose Stream first.",
                        )
                    }
                    is AudiobookPlaybackResult.Failed -> if (generation == streamGeneration) {
                        val failedSource = findSourceByOperationKey(operationKey) ?: _uiState.value.item
                        _uiState.value = _uiState.value.copy(
                            failedStreamSource = failedSource,
                            sourceActionMessage = null,
                            sourceActionError = streamErrorMessage(result.reason),
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (generation == streamGeneration) {
                    _uiState.value = _uiState.value.copy(
                        failedStreamSource = findSourceByOperationKey(operationKey) ?: _uiState.value.item,
                        sourceActionError = "Unable to start audiobook playback. Try again.",
                    )
                }
            } finally {
                if (generation == streamGeneration && _uiState.value.streamResolvingSourceId == operationKey) {
                    _uiState.value = _uiState.value.copy(streamResolvingSourceId = null)
                }
            }
        }
    }

    private fun findSourceByOperationKey(operationKey: String): LibraryItemEntity? =
        _uiState.value.sources.asSequence().flatMap { it.items.asSequence() }
            .firstOrNull { AudiobookSourceOperationIdentity.key(it) == operationKey }

    private fun streamErrorMessage(reason: AudiobookStreamResult): String = reason.toUserMessage()

    fun togglePlayPause() {
        playerManager.togglePlayPause()
    }

    fun seekBy(offsetMs: Long) {
        playerManager.seekBy(offsetMs)
    }

    fun previousChapter() {
        playerManager.seekToPreviousChapter()
    }

    fun nextChapter() {
        playerManager.seekToNextChapter()
    }

    fun stopPlayback() {
        playerManager.stop()
    }

    fun openMetadataEditor() {
        val item = _uiState.value.item ?: return
        _uiState.value = _uiState.value.copy(
            metadataEditForm = MetadataEditMapper.fromItem(item),
            metadataEditError = null,
        )
    }

    fun dismissMetadataEditor() {
        if (_uiState.value.isSavingMetadata) return
        val imported = _uiState.value.metadataImportedArtwork
        _uiState.value = _uiState.value.copy(
            metadataEditForm = null,
            metadataEditError = null,
            metadataImportedArtwork = emptyList(),
        )
        // Cancelling discards the picks, so the copies they made must go too.
        pruneImportedArtwork(imported, keep = _uiState.value.item?.coverUrl)
    }

    /**
     * Copies a picked image into managed storage and selects it in the open
     * editor. The draft is only updated if the editor is still open by the time
     * the copy finishes, so a dismissal mid-import does not resurrect the dialog.
     */
    fun pickArtwork(uri: Uri) {
        val itemId = _uiState.value.item?.id ?: return
        if (_uiState.value.metadataEditForm == null) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isImportingArtwork = true)
            val imported = artworkStore.import(itemId, uri)
            val state = _uiState.value
            val form = state.metadataEditForm
            if (imported == null) {
                _uiState.value = state.copy(
                    isImportingArtwork = false,
                    metadataEditError = "That image could not be read, or is larger than 8 MB.",
                )
                return@launch
            }
            if (form == null) {
                artworkStore.deleteLocal(imported)
                _uiState.value = state.copy(isImportingArtwork = false)
                return@launch
            }
            _uiState.value = state.copy(
                metadataEditForm = form.copy(coverUrl = imported),
                metadataEditError = null,
                metadataImportedArtwork = state.metadataImportedArtwork + imported,
                isImportingArtwork = false,
            )
        }
    }

    /**
     * Deletes every imported cover in [candidates] except [keep], which is the
     * one the item ended up pointing at. Remote URLs are ignored by the store,
     * so passing a provider cover as [keep] is safe.
     */
    private fun pruneImportedArtwork(candidates: List<String>, keep: String?) {
        val doomed = candidates.filter { it != keep }
        if (doomed.isEmpty()) return
        viewModelScope.launch {
            doomed.forEach { artworkStore.deleteLocal(it) }
        }
    }

    fun updateMetadataDraft(form: MetadataEditForm) {
        _uiState.value = _uiState.value.copy(
            metadataEditForm = form,
            metadataEditError = null,
        )
    }

    fun saveMetadata() {
        val form = _uiState.value.metadataEditForm ?: return
        val validation = MetadataEditMapper.validate(form)
        val metadata = validation.metadata
        if (metadata == null) {
            _uiState.value = _uiState.value.copy(metadataEditError = validation.error)
            return
        }

        viewModelScope.launch {
            val currentItem = _uiState.value.item ?: return@launch
            _uiState.value = _uiState.value.copy(
                isSavingMetadata = true,
                metadataEditError = null,
            )

            val updated = currentItem.copy(
                title = metadata.title,
                author = metadata.author,
                narrator = metadata.narrator,
                language = metadata.language,
                abridged = metadata.abridged,
                edition = metadata.edition,
                description = metadata.description,
                seriesName = metadata.seriesName,
                seriesNumber = metadata.seriesNumber,
                releaseDate = metadata.releaseDate,
                coverUrl = metadata.coverUrl,
            )

            if (updated.id > 0L) {
                libraryRepository.updateMetadata(
                    id = updated.id,
                    title = updated.title,
                    author = updated.author,
                    description = updated.description,
                    narrator = updated.narrator,
                    language = updated.language,
                    abridged = updated.abridged,
                    edition = updated.edition,
                    releaseDate = updated.releaseDate,
                    coverUrl = updated.coverUrl,
                    seriesName = updated.seriesName,
                    seriesNumber = updated.seriesNumber,
                )
            }

            // Every local copy made in this editor session except the one now on
            // the item, plus the item's previous local cover if it was replaced.
            val importedArtwork = _uiState.value.metadataImportedArtwork
            val supersededArtwork = currentItem.coverUrl
                ?.takeIf { ArtworkCandidates.isLocal(it) && it != updated.coverUrl }

            _uiState.value = _uiState.value.copy(
                item = updated,
                metadataEditForm = null,
                metadataEditError = null,
                metadataImportedArtwork = emptyList(),
                isSavingMetadata = false,
            )
            pruneImportedArtwork(
                importedArtwork + listOfNotNull(supersededArtwork),
                keep = updated.coverUrl,
            )
            beginSourceSearch { generation ->
                searchSources(updated, generation = generation)
            }
        }
    }

    fun saveToLibrary() {
        val currentItem = _uiState.value.item ?: return
        if (currentItem.id > 0L) return

        viewModelScope.launch {
            val sourceId = libraryIdentitySourceId(currentItem)
            val existing = libraryRepository.findBySource(currentItem.source.name, sourceId)
            val savedItem: LibraryItemEntity
            val shouldAttemptDownload: Boolean
            if (existing != null) {
                savedItem = existing
                shouldAttemptDownload = false
            } else {
                val itemToSave = currentItem.copy(
                    id = 0L,
                    sourceId = sourceId,
                    localFilePath = null,
                    downloadError = null,
                )
                val newId = libraryRepository.insert(itemToSave)
                savedItem = itemToSave.copy(id = newId)
                shouldAttemptDownload = true
            }

            val enrichedItem = enrichSavedLibraryMetadata(savedItem)

            _uiState.value = _uiState.value.copy(
                item = enrichedItem,
                sourceActionMessage = null,
                sourceActionError = null,
            )
            if (existing == null) {
                snackbarController.show("Added to library")
            }
            markMatchingSource(enrichedItem)
            if (shouldAttemptDownload) {
                _uiState.value = _uiState.value.copy(sourceActionMessage = "Starting download...")
                addSource(enrichedItem)
            }
        }
    }

    private suspend fun enrichSavedLibraryMetadata(item: LibraryItemEntity): LibraryItemEntity {
        val needsCover = item.coverUrl.isNullOrBlank()
        val needsDescription = LibrarySynopsisPolicy.needsEnrichment(item.description)
        if (!needsCover && !needsDescription) return item

        val audibleResult = audibleRepository
            .search(item.title, item.author, "us")
            .getOrNull()
            ?.firstOrNull()
            ?: return item

        val enrichedItem = item.copy(
            coverUrl = if (needsCover) audibleResult.coverUrl?.takeIf { it.isNotBlank() } else item.coverUrl,
            description = if (needsDescription) {
                audibleResult.description.takeIf { it.isNotBlank() } ?: item.description
            } else {
                item.description
            },
        )
        if (enrichedItem == item) return item

        libraryRepository.update(enrichedItem)
        return enrichedItem
    }

    private suspend fun findSavedLibraryItem(item: LibraryItemEntity): LibraryItemEntity? =
        libraryIdentitySourceId(item)
            .takeIf { it.isNotBlank() }
            ?.let { sourceId -> libraryRepository.findBySource(item.source.name, sourceId) }

    private fun libraryIdentitySourceId(item: LibraryItemEntity): String =
        item.sourceId.ifBlank {
            item.remoteUrl?.takeIf { it.isNotBlank() }?.hashCode()?.toString()
                ?: listOf(item.source.name, item.title, item.author)
                    .joinToString(":")
                    .normalizedSearchText()
                    .hashCode()
                    .toString()
        }

    private suspend fun enrichCoverArt(sourceResults: List<SourceResult>) {
        val missingCoverItems = sourceResults.flatMap { sourceResult ->
            sourceResult.items
                .filter { it.coverUrl.isNullOrBlank() }
                .map { sourceResult.scraperName to it }
        }

        coroutineScope {
            missingCoverItems.map { (scraperName, sourceItem) ->
                async {
                    val coverUrl = audibleRepository
                        .search(sourceItem.title, sourceItem.author, "us")
                        .getOrNull()
                        ?.firstOrNull()
                        ?.coverUrl
                        ?.takeIf { it.isNotBlank() }

                    if (coverUrl != null) {
                        _uiState.update { state ->
                            state.copy(
                                sources = state.sources.map { sourceResult ->
                                    if (sourceResult.scraperName != scraperName) {
                                        sourceResult
                                    } else {
                                        sourceResult.copy(
                                            items = sourceResult.items.map { item ->
                                                if (item.matchesSourceItem(sourceItem) && item.coverUrl.isNullOrBlank()) {
                                                    item.copy(coverUrl = coverUrl)
                                                } else {
                                                    item
                                                }
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }.awaitAll()
        }
    }

    fun confirmPendingDownload() {
        val proceed = pendingDownloadProceed
        pendingDownloadProceed = null
        _uiState.value = _uiState.value.copy(
            pendingDownloadConfirmation = null,
            pendingDownloadIsRetry = false,
        )
        proceed?.let { action ->
            viewModelScope.launch { action() }
        }
    }

    fun dismissPendingDownload() {
        pendingDownloadProceed = null
        _uiState.value = _uiState.value.copy(
            pendingDownloadConfirmation = null,
            pendingDownloadIsRetry = false,
        )
    }

    private suspend fun checkNetworkBeforeDownload(
        item: LibraryItemEntity,
        isRetry: Boolean,
        proceed: suspend () -> Unit,
    ) {
        if (!downloadNetworkPolicy.hasInternetConnection()) {
            _uiState.value = _uiState.value.copy(
                sourceActionMessage = null,
                sourceActionError = "No validated internet connection. Check your network and try again.",
            )
            return
        }
        val allowMobileDataDownloads = userSettingsDao.get()?.allowMobileDataDownloads == true
        if (downloadNetworkPolicy.isWifiConnected() || allowMobileDataDownloads) {
            proceed()
            return
        }
        pendingDownloadProceed = proceed
        _uiState.value = _uiState.value.copy(
            pendingDownloadConfirmation = item,
            pendingDownloadIsRetry = isRetry,
        )
    }

    fun addSource(target: LibraryItemEntity) {
        viewModelScope.launch {
            checkNetworkBeforeDownload(target, isRetry = false) {
                startAddSourceDownload(target)
            }
        }
    }

    private suspend fun startAddSourceDownload(target: LibraryItemEntity) {
        if (target.shouldResumeDownload()) {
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
            _uiState.value = _uiState.value.copy(
                sourceActionError = "This source has no downloadable URL.",
                sourceActionMessage = null,
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            sourceAddingId = target.sourceId,
            sourceActionError = null,
            sourceActionMessage = "Starting download...",
        )

        val settings = userSettingsDao.get() ?: com.forgeandfable.data.local.entity.UserSettingsEntity()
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
            _uiState.value = _uiState.value.copy(
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = null,
                sourceActionError = "Real-Debrid cannot download this source.",
            )
        } else if (shouldUseTorBox || (torBoxEnabled && torBoxAddSourceType != null)) {
            startTorBoxSource(target, remote, torBoxAddSourceType)
        } else if (torBoxEnabled) {
            _uiState.value = _uiState.value.copy(
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = null,
                sourceActionError = "TorBox cannot download this source. Enable Real-Debrid in Settings to use this link.",
            )
        } else {
            _uiState.value = _uiState.value.copy(
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = null,
                sourceActionError = "Choose a download provider in Settings before downloading.",
            )
        }
    }

    private suspend fun startTorBoxSource(
        target: LibraryItemEntity,
        remote: String?,
        addSourceType: TorBoxSourceType? = null,
    ) {
        if (DownloadSourcePolicy.canDirectDownloadTorBoxSource(target)) {
            downloadDirectTorBoxSource(target)
        } else if (target.torBoxTorrentId != null && !DownloadSourcePolicy.canStartTorBoxDownload(remote)) {
            val sourceType = TorBoxSourceType.fromSourceId(target.sourceId)
            val queuedItem = target.copy(
                downloadStatus = DownloadStatus.QUEUED,
                downloadError = null,
            )
            val newId = upsertLibraryItem(queuedItem)
            val savedItem = queuedItem.copy(id = newId)
            markMatchingSource(savedItem)
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking TorBox",
                sourceActionError = null,
            )
            waitForTorBoxAndMaybeDownload(savedItem, fallbackHash = null, manual = true, sourceType = sourceType)
        } else if (DownloadSourcePolicy.canStartTorBoxDownload(remote)) {
            val remoteForTorBox = remote.orEmpty()
            val preparedItem = prepareLibraryItem(target, remoteForTorBox)
            val createResult = if (preparedItem.torBoxTorrentId == null) {
                submitTorBoxTorrent(remoteForTorBox) ?: return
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
            val newId = upsertLibraryItem(queuedItem)
            val savedItem = queuedItem.copy(id = newId)
            markMatchingSource(savedItem)

            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking TorBox queue",
                sourceActionError = null,
            )
            waitForTorBoxAndMaybeDownload(savedItem, createResult.hash, manual = false)
        } else if (addSourceType == TorBoxSourceType.USENET || addSourceType == TorBoxSourceType.WEBDL) {
            val remoteForTorBox = remote.orEmpty()
            val createResult = submitTorBoxSource(addSourceType, remoteForTorBox, target.title) ?: return
            val itemId = createResult.torrentId
            if (itemId == null) {
                _uiState.value = _uiState.value.copy(
                    sourceAddingId = null,
                    downloadProgress = null,
                    sourceActionMessage = null,
                    sourceActionError = "TorBox accepted the source but did not return a ${addSourceType.label} ID.",
                )
                return
            }
            val torBoxSourceId = addSourceType.sourceId(itemId)
            val torBoxPreparedItem = prepareLibraryItem(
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
            val newId = upsertLibraryItem(queuedItem)
            val savedItem = queuedItem.copy(id = newId)
            markMatchingSource(savedItem)

            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking TorBox ${addSourceType.label}",
                sourceActionError = null,
            )
            waitForTorBoxAndMaybeDownload(savedItem, fallbackHash = null, manual = false, sourceType = addSourceType)
        } else {
            _uiState.value = _uiState.value.copy(
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = null,
                sourceActionError = DownloadSourcePolicy.TORBOX_ONLY_ERROR,
            )
        }
    }

    fun chooseTorBoxFile(file: TorBoxDownloadableFile) {
        chooseDebridFile(file.toPendingFile())
    }

    fun chooseDebridFile(file: DebridDownloadableFile) {
        viewModelScope.launch {
            val itemId = _uiState.value.pendingLibraryItemId ?: return@launch
            val torrentId = _uiState.value.pendingTorrentId ?: return@launch
            val item = libraryRepository.getById(itemId) ?: return@launch
            runWithDownloadLock(item.id) {
                when (file.provider) {
                    DownloadProvider.TORBOX -> {
                        val torBoxTorrentId = torrentId.toIntOrNull() ?: return@runWithDownloadLock
                        downloadTorBoxFile(
                            item,
                            torBoxTorrentId,
                            file.toTorBoxFile(),
                            TorBoxSourceType.fromSourceId(item.sourceId),
                        )
                    }
                    DownloadProvider.REAL_DEBRID -> downloadRealDebridFile(item, torrentId, file.toRealDebridFile())
                }
            }
        }
    }

    fun retryPendingDownload() {
        viewModelScope.launch {
            val stateItem = _uiState.value.item ?: return@launch
            val savedItem = stateItem.id.takeIf { it > 0 }?.let { libraryRepository.getById(it) } ?: stateItem
            if (savedItem.shouldResumeDownload()) {
                checkNetworkBeforeDownload(savedItem, isRetry = false) {
                    val acquired = runWithDownloadLock(savedItem.id) {
                        resumeSavedDownload(savedItem, manual = true)
                    }
                    if (!acquired) {
                        _uiState.value = _uiState.value.copy(
                            sourceActionError = null,
                            sourceActionMessage = "Download is already running\u2014give it a moment\u2026",
                        )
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
                _uiState.value = _uiState.value.copy(
                    sourceActionError = null,
                    sourceActionMessage = "Retrying download\u2026",
                )
                checkNetworkBeforeDownload(resetItem, isRetry = true) {
                    startAddSourceDownload(resetItem)
                }
            }
        }
    }

    private suspend fun prepareMagnetForDebridStream(source: LibraryItemEntity): LibraryItemEntity? {
        val state = _uiState.value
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

        _uiState.value = _uiState.value.copy(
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

    private fun debridStreamFailureMessage(source: LibraryItemEntity): String {
        val state = _uiState.value
        return when {
            !state.torBoxEnabled && !state.realDebridEnabled -> TORRENT_SOURCE_NEEDS_DOWNLOAD
            source.torBoxTorrentId != null || !source.realDebridTorrentId.isNullOrBlank() ->
                DEBRID_STREAM_STILL_PREPARING
            else -> DEBRID_STREAM_STILL_PREPARING
        }
    }

    /**
     * Stream must not leave/keep READY, or detail auto-resume and the download
     * worker will treat the title as a pending device download.
     */
    private suspend fun clearReadyStatusForStream(item: LibraryItemEntity): LibraryItemEntity {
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
        markMatchingSource(cleared)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(cleared),
        )
        return cleared
    }

    private suspend fun prepareTorBoxStream(
        source: LibraryItemEntity,
        allowLongWait: Boolean,
    ): LibraryItemEntity? {
        val remote = source.remoteUrl.orEmpty()
        if (tokenProvider.getToken().isNullOrBlank()) return null
        val preparedItem = prepareLibraryItem(source, remote)
        val createResult = submitTorBoxTorrent(remote) ?: return null
        val torrentId = createResult.torrentId ?: return null
        var current = preparedItem.copy(
            source = ContentSource.TORBOX,
            sourceId = TorBoxSourceType.TORRENT.sourceId(torrentId),
            torBoxTorrentId = torrentId,
            downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
            downloadError = null,
        )
        val newId = upsertLibraryItem(current)
        current = current.copy(id = newId)
        markMatchingSource(current)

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
                        _uiState.value = _uiState.value.copy(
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
                                markMatchingSource(ready)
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
                                markMatchingSource(ready)
                                ready
                            }
                            is DownloadContentSelection.Choose,
                            DownloadContentSelection.Incompatible -> null
                        }
                    }
                }
            } else {
                _uiState.value = _uiState.value.copy(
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
        val preparedItem = prepareRealDebridLibraryItem(source, remote)
        val createResult = submitRealDebridMagnet(remote) ?: return null
        var current = preparedItem.copy(
            source = ContentSource.REAL_DEBRID,
            sourceId = RealDebridSourceIdentity.torrentSourceId(createResult.torrentId),
            realDebridTorrentId = createResult.torrentId,
            downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
            downloadError = null,
        )
        val newId = upsertLibraryItem(current)
        current = current.copy(id = newId)
        markMatchingSource(current)

        val attempts = if (allowLongWait) REAL_DEBRID_STREAM_POLL_ATTEMPTS else REAL_DEBRID_POLL_ATTEMPTS
        repeat(attempts) { attempt ->
            val torrentResult = realDebridRepository.fetchTorrent(createResult.torrentId)
            val torrent = torrentResult.getOrNull() ?: run {
                _uiState.value = _uiState.value.copy(
                    sourceActionMessage = "Waiting for Real-Debrid to accept the torrent...",
                )
                if (attempt < attempts - 1) delay(REAL_DEBRID_POLL_DELAY_MS)
                return@repeat
            }
            when (val readiness = realDebridRepository.readiness(torrent)) {
                is RealDebridReadiness.Failed -> return null
                is RealDebridReadiness.Waiting -> {
                    _uiState.value = _uiState.value.copy(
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
                            markMatchingSource(ready)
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
                            markMatchingSource(ready)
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

    private suspend fun submitTorBoxTorrent(remote: String): TorBoxCreateResult? {
        val torrentResult = torBoxRepository.submitTorrent(remote)
        val createResult = torrentResult.getOrNull()
        if (torrentResult.isFailure || createResult == null) {
            val error = torrentResult.exceptionOrNull()
            _uiState.value = _uiState.value.copy(
                sourceAddingId = null,
                sourceActionError = error?.message ?: "Failed to queue torrent on TorBox",
                sourceActionMessage = null,
            )
            return null
        }
        return createResult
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
            val error = sourceResult.exceptionOrNull()
            _uiState.value = _uiState.value.copy(
                sourceAddingId = null,
                sourceActionError = error?.message ?: "Failed to queue ${sourceType.label} on TorBox",
                sourceActionMessage = null,
            )
            return null
        }
        return createResult
    }

    private suspend fun startRealDebridSource(target: LibraryItemEntity, remote: String) {
        val token = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).orEmpty()
        if (token.isBlank()) {
            _uiState.value = _uiState.value.copy(
                sourceAddingId = null,
                sourceActionError = "Add your Real-Debrid API token in Settings before downloading.",
                sourceActionMessage = null,
            )
            return
        }

        if (target.realDebridTorrentId != null || target.source == ContentSource.REAL_DEBRID) {
            val prepared = prepareDirectRealDebridItem(target).copy(
                downloadStatus = DownloadStatus.QUEUED,
                downloadError = null,
            )
            val newId = upsertLibraryItem(prepared)
            val savedItem = prepared.copy(id = newId)
            markMatchingSource(savedItem)
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking Real-Debrid",
                sourceActionError = null,
            )
            waitForRealDebridAndMaybeDownload(savedItem, manual = true)
            return
        }

        if (DownloadSourcePolicy.isMagnetUrl(remote)) {
            val preparedItem = prepareRealDebridLibraryItem(target, remote)
            val createResult = submitRealDebridMagnet(remote) ?: return
            val queuedItem = preparedItem.copy(
                source = ContentSource.REAL_DEBRID,
                sourceId = RealDebridSourceIdentity.torrentSourceId(createResult.torrentId),
                realDebridTorrentId = createResult.torrentId,
                downloadStatus = DownloadStatus.QUEUED,
                downloadError = null,
            )
            val newId = upsertLibraryItem(queuedItem)
            val savedItem = queuedItem.copy(id = newId)
            markMatchingSource(savedItem)
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(savedItem),
                sourceActionMessage = "Checking Real-Debrid",
                sourceActionError = null,
            )
            waitForRealDebridAndMaybeDownload(savedItem, manual = false)
        } else {
            val prepared = prepareRealDebridLibraryItem(target, remote).copy(
                source = ContentSource.REAL_DEBRID,
                sourceId = stableSourceId(target, remote),
                downloadStatus = DownloadStatus.DOWNLOADING,
                downloadError = null,
            )
            val newId = upsertLibraryItem(prepared)
            downloadDirectRealDebridLink(prepared.copy(id = newId), remote)
        }
    }

    private suspend fun submitRealDebridMagnet(remote: String): RealDebridCreateResult? {
        val result = realDebridRepository.addMagnet(remote)
        val createResult = result.getOrNull()
        if (result.isFailure || createResult == null) {
            _uiState.value = _uiState.value.copy(
                sourceAddingId = null,
                sourceActionError = result.exceptionOrNull()?.message ?: "Failed to add magnet to Real-Debrid",
                sourceActionMessage = null,
            )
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
                        markDownloadFailed(currentItem, readiness.reason)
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
                            markDownloadFailed(currentItem, "TorBox is ready but no book/audio files were found")
                            return
                        }

                        when (val selection = DownloadContentSelectionPolicy.select(
                            requestedMediaType = currentItem.mediaType,
                            files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                            selectedFileId = currentItem.torBoxFileId,
                        )) {
                            is DownloadContentSelection.Single -> readiness.files.firstOrNull { it.id == selection.fileId }
                                ?.let { maybeDownloadTorBoxFile(currentItem, torrent.id, it, manual, sourceType) }
                            is DownloadContentSelection.GroupedAudio -> maybeDownloadGroupedTorBoxAudioParts(
                                item = currentItem,
                                torrentId = torrent.id,
                                files = readiness.files.filter { it.id in selection.fileIds },
                                manual = manual,
                                sourceType = sourceType,
                            )
                            is DownloadContentSelection.Choose -> showTorBoxFileChoice(currentItem, torrent.id, readiness.files, selection.fileIds)
                            DownloadContentSelection.Incompatible -> markDownloadFailed(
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
            val waiting = updateWaiting(
                currentItem,
                "TorBox is preparing this download. This will continue automatically.",
            )
            scheduleDebridRetry(waiting)
        } else {
            val waiting = updateWaiting(
                currentItem,
                "TorBox accepted this request and is preparing it. This will continue automatically.",
            )
            scheduleDebridRetry(waiting)
        }
    }

    private suspend fun waitForRealDebridAndMaybeDownload(
        item: LibraryItemEntity,
        manual: Boolean = false,
    ) {
        var currentItem = item
        val torrentId = currentItem.realDebridTorrentId
        if (torrentId.isNullOrBlank()) {
            markDownloadFailed(currentItem, "Real-Debrid did not provide a torrent ID.")
            return
        }

        repeat(REAL_DEBRID_POLL_ATTEMPTS) { attempt ->
            val torrentResult = realDebridRepository.fetchTorrent(torrentId)
            val torrent = torrentResult.getOrNull()
            if (torrentResult.isFailure) {
                markDownloadFailed(currentItem, torrentResult.exceptionOrNull()?.message ?: "Failed to check Real-Debrid")
                return
            }
            if (torrent == null) {
                currentItem = updateWaiting(currentItem, "Waiting for Real-Debrid to show queued item")
            } else {
                when (val readiness = realDebridRepository.readiness(torrent)) {
                    is RealDebridReadiness.Failed -> {
                        markDownloadFailed(currentItem, readiness.reason)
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
                            markDownloadFailed(currentItem, "Real-Debrid is ready but no book/audio files were found.")
                            return
                        }
                        when (val selection = DownloadContentSelectionPolicy.select(
                            requestedMediaType = currentItem.mediaType,
                            files = readiness.files.map { DownloadContentCandidate(it.id, it.mediaType) },
                            selectedFileId = currentItem.realDebridFileId,
                        )) {
                            is DownloadContentSelection.Single -> readiness.files.firstOrNull { it.id == selection.fileId }
                                ?.let { maybeDownloadRealDebridFile(currentItem, torrent.id, it, manual) }
                            is DownloadContentSelection.GroupedAudio -> maybeDownloadGroupedRealDebridAudioParts(
                                item = currentItem,
                                torrentId = torrent.id,
                                files = readiness.files.filter { it.id in selection.fileIds },
                                manual = manual,
                            )
                            is DownloadContentSelection.Choose -> showRealDebridFileChoice(currentItem, torrent.id, readiness.files, selection.fileIds)
                            DownloadContentSelection.Incompatible -> markDownloadFailed(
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

        val waiting = updateWaiting(
            currentItem,
            "Real-Debrid is preparing this download. This will continue automatically.",
        )
        scheduleDebridRetry(waiting)
    }

    private fun showTorBoxFileChoice(
        item: LibraryItemEntity,
        torrentId: Int,
        files: List<TorBoxDownloadableFile>,
        compatibleIds: List<Int>,
    ) {
        _uiState.value = _uiState.value.copy(
            sourceAddingId = null,
            pendingFiles = files.filter { it.id in compatibleIds }.map { it.toPendingFile() },
            pendingLibraryItemId = item.id,
            pendingTorrentId = torrentId.toString(),
            sourceActionMessage = "Choose an audiobook file to download",
            sourceActionError = null,
        )
    }

    private fun showRealDebridFileChoice(
        item: LibraryItemEntity,
        torrentId: String,
        files: List<RealDebridDownloadableFile>,
        compatibleIds: List<Int>,
    ) {
        _uiState.value = _uiState.value.copy(
            sourceAddingId = null,
            pendingFiles = files.filter { it.id in compatibleIds }.map { it.toPendingFile() },
            pendingLibraryItemId = item.id,
            pendingTorrentId = torrentId,
            sourceActionMessage = "Choose an audiobook file to download",
            sourceActionError = null,
        )
    }

    private fun autoResumeDownloads(sourceResults: List<SourceResult>) {
        sourceResults
            .flatMap { it.items }
            .distinctBy { it.id.takeIf { id -> id > 0 } ?: it.sourceId.hashCode().toLong() }
            .forEach { autoResumeDownload(it, manual = false) }
    }

    private fun autoResumeDownload(item: LibraryItemEntity, manual: Boolean) {
        // Stream prepare used to leave audiobooks as READY; auto-resuming that
        // status starts a full device download the user never requested. Explicit
        // Add & Download still resumes READY via startAddSourceDownload(manual).
        if (
            !manual &&
            item.mediaType == MediaType.AUDIOBOOK &&
            item.downloadStatus == DownloadStatus.READY
        ) {
            return
        }
        if (!item.shouldResumeDownload() || item.id <= 0L || !autoResumingItemIds.add(item.id)) {
            return
        }
        viewModelScope.launch {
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

    private suspend fun resumeSavedDownload(item: LibraryItemEntity, manual: Boolean) {
        val savedItem = item.id.takeIf { it > 0 }?.let { libraryRepository.getById(it) } ?: item
        if (!savedItem.shouldResumeDownload()) return
        if (savedItem.realDebridTorrentId != null || savedItem.source == ContentSource.REAL_DEBRID) {
            if (savedItem.realDebridTorrentId.isNullOrBlank() &&
                !DownloadSourcePolicy.isMagnetUrl(savedItem.remoteUrl) &&
                !savedItem.remoteUrl.isNullOrBlank()
            ) {
                downloadDirectRealDebridLink(savedItem, savedItem.remoteUrl)
                return
            }
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(savedItem),
                sourceAddingId = savedItem.sourceId,
                sourceActionMessage = "Checking Real-Debrid",
                sourceActionError = null,
            )
            waitForRealDebridAndMaybeDownload(savedItem, manual)
            return
        }
        if (DownloadSourcePolicy.canDirectDownloadTorBoxSource(savedItem)) {
            downloadDirectTorBoxSource(savedItem)
            return
        }
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(savedItem),
            sourceAddingId = savedItem.sourceId,
            sourceActionMessage = when (savedItem.downloadStatus) {
                DownloadStatus.READY -> "Downloading to device"
                DownloadStatus.DOWNLOADING -> "Downloading to device"
                else -> "Checking TorBox"
            },
            sourceActionError = null,
        )
        waitForTorBoxAndMaybeDownload(
            savedItem,
            TorBoxRepository.extractInfoHash(savedItem.remoteUrl.orEmpty()),
            manual,
            sourceType = TorBoxSourceType.fromSourceId(savedItem.sourceId),
        )
    }

    private suspend fun updateWaiting(item: LibraryItemEntity, message: String): LibraryItemEntity {
        val waiting = item.copy(
            downloadStatus = DownloadStatus.WAITING,
            downloadError = message,
        )
        libraryRepository.update(waiting)
        markMatchingSource(waiting)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(waiting),
            sourceAddingId = waiting.sourceId,
            sourceActionMessage = message,
            sourceActionError = null,
        )
        scheduleDebridRetry(waiting)
        return waiting
    }

    private suspend fun downloadDirectTorBoxSource(item: LibraryItemEntity) {
        queueTransfer(prepareDirectTorBoxItem(item))
    }

    private suspend fun downloadGroupedTorBoxAudioParts(
        savedItem: LibraryItemEntity,
        parts: List<TorBoxAudioPart>,
        token: String,
        sourceType: TorBoxSourceType,
    ) {
        queueTransfer(savedItem.copy(torBoxAudioParts = TorBoxAudioParts.encode(parts)))
    }

    private suspend fun downloadGroupedRealDebridAudioParts(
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

    private suspend fun queueTransfer(item: LibraryItemEntity) {
        val id = upsertLibraryItem(item.copy(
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
        markMatchingSource(queued)
        val settings = userSettingsDao.get()
        DebridDownloadRetryWorker.enqueueItem(appContext, queued.id, settings?.allowMobileDataDownloads == true)
        // The row may have only just been created (download straight from a
        // search result), so this is the first point its progress is observable.
        observeDownloadState(queued.id)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(queued),
            sourceAddingId = queued.sourceId,
            downloadProgress = null,
            sourceActionMessage = "Download queued",
            sourceActionError = null,
            pendingFiles = emptyList(),
            pendingLibraryItemId = null,
            pendingTorrentId = null,
        )
    }

    private fun rollBackDownloadedParts(downloadedParts: Iterable<DebridAudioPart>) {
        appStorageDownloader.cleanUpCompletedDownloads(downloadedParts.mapNotNull { it.localPath })
    }

    private fun torBoxDownloadFailureMessage(requestError: String?, downloadError: Throwable): String {
        val downloadMessage = downloadError.message ?: "Failed to download file"
        return if (requestError.isNullOrBlank()) {
            downloadMessage
        } else {
            "TorBox requestdl failed: $requestError. Fallback download also failed: $downloadMessage"
        }
    }

    private fun directTorBoxFileName(item: LibraryItemEntity): String {
        val title = item.title.ifBlank { item.sourceId.ifBlank { "download" } }
        val extension = when (item.format) {
            MediaFormat.EPUB -> ".epub"
            MediaFormat.PDF -> ".pdf"
            MediaFormat.MOBI -> ".mobi"
            MediaFormat.AZW3 -> ".azw3"
            MediaFormat.MP3 -> ".mp3"
            MediaFormat.M4B -> ".m4b"
            MediaFormat.M4A -> ".m4a"
            MediaFormat.OGG -> ".ogg"
            MediaFormat.AAC -> ".aac"
            MediaFormat.FLAC -> ".flac"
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

    /**
     * Observe the persisted chapter count for [itemId] and publish it to the UI
     * state. A cheap pre-play signal that chapter detection succeeded for both
     * single- and multi-file audiobooks.
     */
    /**
     * Read-only mirror of the shared progress row, so the primary action can say
     * how far in you are. Nothing here writes progress — playback and the reader
     * remain its only authors.
     */
    private fun observeReadingProgress(itemId: Long) {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            libraryRepository.observeProgress(itemId).collect { progress ->
                _uiState.value = _uiState.value.copy(
                    readingProgress = progress?.progress?.toFloat()?.coerceIn(0f, 1f),
                    isCompleted = progress?.isCompleted == true,
                )
            }
        }
    }

    // ── Linked editions ──────────────────────────────────────────

    /**
     * Track the other editions of this work and how far each one has got, so the
     * screen can offer to pick up in the other format at the equivalent point.
     */
    private fun observeLinkedEditions(itemId: Long) {
        linkedEditionsJob?.cancel()
        linkedEditionsJob = viewModelScope.launch {
            libraryRepository.observeLinkedEditions(itemId).collect { editions ->
                val withProgress = editions.map { edition ->
                    LinkedEdition(
                        item = edition,
                        progress = libraryRepository.getProgress(edition.id)
                            ?.progress?.toFloat()?.coerceIn(0f, 1f) ?: 0f,
                    )
                }
                _uiState.update { it.copy(linkedEditions = withProgress) }
            }
        }
    }

    fun openEditionPicker() {
        val itemId = loadedItemId ?: return
        viewModelScope.launch {
            val candidates = libraryRepository.editionLinkCandidates(itemId)
            _uiState.update { it.copy(editionCandidates = candidates, isEditionPickerOpen = true) }
        }
    }

    fun dismissEditionPicker() {
        _uiState.update { it.copy(isEditionPickerOpen = false, editionCandidates = emptyList()) }
    }

    fun linkEdition(otherItemId: Long) {
        val itemId = loadedItemId ?: return
        viewModelScope.launch {
            libraryRepository.linkEditions(itemId, otherItemId)
            _uiState.update {
                it.copy(
                    isEditionPickerOpen = false,
                    editionCandidates = emptyList(),
                    sourceActionMessage = "Editions linked — position will stay in sync",
                )
            }
        }
    }

    fun unlinkEdition(otherItemId: Long) {
        viewModelScope.launch {
            libraryRepository.unlinkEdition(otherItemId)
            _uiState.update { it.copy(sourceActionMessage = "Edition unlinked") }
        }
    }

    private fun observeChapterCount(itemId: Long) {
        viewModelScope.launch {
            chapterRepository.observe(itemId).collect { chapters ->
                _uiState.value = _uiState.value.copy(chapterCount = chapters.size)
            }
        }
    }

    /**
     * Mirror the transfer worker's durable download state onto this screen.
     *
     * The item is otherwise loaded once via [LibraryRepository.getById], so a
     * download running in the background never moved the panel off 0%. Only the
     * download-owned fields are merged — [mergeDownloadState] deliberately
     * leaves title/author/cover alone so an in-flight metadata edit isn't
     * clobbered by a progress tick.
     */
    private fun observeDownloadState(itemId: Long) {
        downloadStateJob?.cancel()
        downloadStateJob = viewModelScope.launch {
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
                    _uiState.update { state ->
                        val current = state.item ?: return@update state
                        state.copy(
                            item = current.mergeDownloadState(stored),
                            downloadProgress = activeDownloadProgress(stored),
                        )
                    }
                }
        }
    }

    /** Shared with Home so both screens agree; see [DownloadProgressDisplay]. */
    private fun activeDownloadProgress(item: LibraryItemEntity): Float? =
        DownloadProgressDisplay.fractionOrNull(item.downloadStatus, item.downloadProgress)

    private suspend fun downloadDirectRealDebridLink(item: LibraryItemEntity, remote: String) {
        queueTransfer(item.copy(remoteUrl = remote))
    }

    private suspend fun downloadTorBoxFile(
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

    private suspend fun downloadRealDebridFile(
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

    private suspend fun maybeDownloadTorBoxFile(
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
            markMatchingSource(ready)
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(ready),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = readyToDownloadMessage("TorBox"),
                sourceActionError = null,
            )
            return
        }

        downloadTorBoxFile(item, torrentId, file, sourceType)
    }

    private suspend fun maybeDownloadGroupedTorBoxAudioParts(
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
        markMatchingSource(ready)

        if (!manual && !canAutoDownload()) {
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(ready),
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
        markMatchingSource(downloading)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(downloading),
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

    private suspend fun maybeDownloadRealDebridFile(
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
            markMatchingSource(ready)
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(ready),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = readyToDownloadMessage("Real-Debrid"),
                sourceActionError = null,
            )
            return
        }

        downloadRealDebridFile(item, torrentId, file)
    }

    private suspend fun maybeDownloadGroupedRealDebridAudioParts(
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
        markMatchingSource(ready)

        if (!manual && !canAutoDownload()) {
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(ready),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = readyToDownloadMessage("Real-Debrid"),
                sourceActionError = null,
            )
            return
        }

        downloadGroupedRealDebridAudioParts(ready, torrentId, files)
    }

    private suspend fun canAutoDownload(): Boolean {
        val settings = userSettingsDao.get()
        return AutoDownloadPolicy.canAutoDownload(
            allowMobileDataDownloads = settings?.allowMobileDataDownloads == true,
            isWifiConnected = downloadNetworkPolicy.isWifiConnected(),
            hasInternetConnection = downloadNetworkPolicy.hasInternetConnection(),
        )
    }

    /** Runs [block] while holding the per-item download lock. Returns false (and does nothing) if the lock is already held, so a Retry tap made while the background worker is mid-flight isn't silently swallowed. */
    private suspend fun runWithDownloadLock(itemId: Long, block: suspend () -> Unit): Boolean {
        if (!DebridDownloadLocks.tryAcquire(itemId)) return false
        try {
            block()
        } finally {
            DebridDownloadLocks.release(itemId)
        }
        return true
    }

    private suspend fun scheduleDebridRetry(item: LibraryItemEntity) {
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

    private fun readyToDownloadMessage(provider: String): String =
        "Ready in $provider. Tap Download to save it to this device."

    private suspend fun markDownloadFailed(item: LibraryItemEntity, message: String) {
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
        markMatchingSource(failed)
        // For transient failures (a flaky CDN, a momentary connection reset) hand off to the
        // background worker so it auto-retries up to the budget instead of forcing the user to
        // tap Retry. Terminal failures surface as a hard error for the user to act on.
        val eligibleForAutoRetry = isTransient && DownloadAttemptPolicy.isRetryEligible(failed)
        if (eligibleForAutoRetry) {
            scheduleDebridRetry(failed)
        }
        _uiState.value = if (eligibleForAutoRetry) {
            _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(failed),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = "Download interrupted\u2014retrying automatically\u2026",
                sourceActionError = null,
            )
        } else {
            _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(failed),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionError = message,
                sourceActionMessage = null,
            )
        }
    }

    private suspend fun prepareLibraryItem(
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
        val metadata = _uiState.value.item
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

    private suspend fun prepareRealDebridLibraryItem(
        target: LibraryItemEntity,
        remote: String,
    ): LibraryItemEntity =
        prepareLibraryItem(target, remote).copy(
            realDebridTorrentId = target.realDebridTorrentId,
            realDebridFileId = target.realDebridFileId,
        )

    private suspend fun prepareDirectRealDebridItem(target: LibraryItemEntity): LibraryItemEntity {
        val existing = libraryRepository.findBySource(target.source.name, target.sourceId)
        val metadata = _uiState.value.item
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

    private suspend fun prepareDirectTorBoxItem(target: LibraryItemEntity): LibraryItemEntity {
        val existing = libraryRepository.findBySource(target.source.name, target.sourceId)
        val metadata = _uiState.value.item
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

    private fun LibraryItemEntity.torBoxRequestSourceId(savedItem: LibraryItemEntity): String =
        if (TorBoxSourceIdentity.hasTorBoxSourceId(sourceId)) sourceId else savedItem.sourceId

    private suspend fun upsertLibraryItem(item: LibraryItemEntity): Long {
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

    private fun stableSourceId(target: LibraryItemEntity, remote: String): String =
        target.sourceId.ifBlank { remote.hashCode().toString() }

    private suspend fun hydrateSourceItem(sourceItem: LibraryItemEntity): LibraryItemEntity {
        val sourceId = stableSourceId(sourceItem, sourceItem.remoteUrl.orEmpty())
        val saved = findSavedSourceDownload(sourceItem.source, sourceId)
            ?: sourceItem.remoteUrl?.let { remote ->
                findSavedSourceDownload(sourceItem.source, remote.hashCode().toString())
            }
        return saved?.let { sourceItem.mergeDownloadState(it) } ?: sourceItem
    }

    private suspend fun findSavedSourceDownload(
        source: ContentSource,
        sourceId: String,
    ): LibraryItemEntity? =
        libraryRepository.findBySource(source.name, sourceId)
            ?: source.takeIf { it != ContentSource.CUSTOM_SCRAPER }?.let {
                libraryRepository.findBySource(ContentSource.CUSTOM_SCRAPER.name, sourceId)
            }

    private fun LibraryItemEntity.mergeDownloadState(download: LibraryItemEntity): LibraryItemEntity =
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
        )

    private fun markMatchingSource(savedItem: LibraryItemEntity) {
        _uiState.update { state ->
            state.copy(
                sources = state.sources.map { sourceResult ->
                    sourceResult.copy(
                        items = sourceResult.items.map { sourceItem ->
                            val sameRemote = !sourceItem.remoteUrl.isNullOrBlank() &&
                                sourceItem.remoteUrl == savedItem.remoteUrl
                            val sameSourceId = sourceItem.sourceId.isNotBlank() &&
                                sourceItem.sourceId == savedItem.sourceId
                            if (sameRemote || sameSourceId
                            ) {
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

    private fun LibraryItemEntity.shouldResumeDownload(): Boolean =
        localFilePath.isNullOrBlank() &&
            downloadStatus in resumableDownloadStatuses &&
            (DownloadSourcePolicy.canStartTorBoxDownload(this) || DownloadSourcePolicy.canStartRealDebridDownload(this))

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

    private fun List<TorBoxDownloadableFile>.toTorBoxDebridAudioParts(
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

    private fun List<RealDebridDownloadableFile>.toRealDebridAudioParts(
        provider: DebridAudioProvider,
    ): List<DebridAudioPart> =
        groupableRealDebridAudioFiles().map { file -> file.toDebridAudioPart(provider) }

    private fun RealDebridDownloadableFile.toDebridAudioPart(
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

    private fun List<DebridAudioPart>.distinctFormatOrUnknown(): MediaFormat =
        map { it.format }.distinct().singleOrNull() ?: MediaFormat.UNKNOWN

    private fun LibraryItemEntity.matchesSourceItem(other: LibraryItemEntity): Boolean {
        return source == other.source &&
            sourceId == other.sourceId &&
            title == other.title &&
            author == other.author &&
            remoteUrl == other.remoteUrl
    }

    private fun sourceItemComparator(target: LibraryItemEntity): Comparator<LibraryItemEntity> =
        compareByDescending<LibraryItemEntity> { sourceMatchScore(target, it) }
            .thenBy { it.format.name }
            .thenBy { it.title.lowercase() }

    private fun sourceMatchScore(target: LibraryItemEntity, candidate: LibraryItemEntity): Int {
        val state = _uiState.value
        return SourceTrustMapper.score(
            target = target,
            candidate = candidate,
            torBoxEnabled = state.torBoxEnabled,
            realDebridEnabled = state.realDebridEnabled,
        )
    }

    private fun String.normalizedSearchText(): String =
        lowercase()
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
            .replace(Regex("""\s+"""), " ")

    private companion object {
        // TorBox WebDL host resolution is asynchronous and commonly takes longer than a
        // minute. Keep the foreground flow alive for two minutes before relying solely on
        // WorkManager's durable exponential-backoff retry loop.
        const val TORBOX_POLL_ATTEMPTS = 24
        const val TORBOX_STREAM_POLL_ATTEMPTS = 60
        const val TORBOX_POLL_DELAY_MS = 5_000L
        const val REAL_DEBRID_POLL_ATTEMPTS = 12
        const val REAL_DEBRID_STREAM_POLL_ATTEMPTS = 36
        const val REAL_DEBRID_POLL_DELAY_MS = 5_000L
        const val SCRAPER_SEARCH_TIMEOUT_MS = 15_000L
        val resumableDownloadStatuses = setOf(
            DownloadStatus.QUEUED,
            DownloadStatus.WAITING,
            DownloadStatus.READY,
            DownloadStatus.DOWNLOADING,
        )
    }
}
