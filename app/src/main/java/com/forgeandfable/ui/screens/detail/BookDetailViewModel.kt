package com.forgeandfable.ui.screens.detail

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.download.DownloadNetworkPolicy
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.keepingSourceQuality
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.ChapterRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.storage.ArtworkStore
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.LibrarySynopsisPolicy
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.AudiobookPlaybackCoordinator
import com.forgeandfable.domain.player.AudiobookPlaybackResult
import com.forgeandfable.domain.player.AudiobookStreamResult
import com.forgeandfable.domain.player.CachedDebridStreamPolicy
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.toUserMessage
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.domain.search.isCurrentSearch
import com.forgeandfable.domain.search.rethrowIfCancelled
import com.forgeandfable.domain.download.DownloadQueueController
import com.forgeandfable.ui.screens.settings.DebridDownloadProviderSelection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import com.forgeandfable.data.download.DownloadRemovalEligibility
import com.forgeandfable.data.download.DownloadRemovalResult
import com.forgeandfable.data.download.DownloadRemover
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.storage.StorageFormatting
import com.forgeandfable.domain.player.UpNextPreferences
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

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
    private val downloadNetworkPolicy: DownloadNetworkPolicy,
    private val playerManager: ForgePlayerManager,
    private val audiobookPlaybackCoordinator: AudiobookPlaybackCoordinator,
    private val chapterRepository: ChapterRepository,
    private val selectedItemHolder: SelectedItemHolder,
    private val snackbarController: SnackbarController,
    private val artworkStore: ArtworkStore,
    private val downloadQueueController: DownloadQueueController,
    private val downloadRemover: DownloadRemover,
    private val upNextPreferences: UpNextPreferences,
    @ApplicationContext
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookDetailUiState())
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()
    val playbackState = playerManager.playbackState

    private val streamCoordinator = BookDetailDebridStreamCoordinator(
        uiState = _uiState,
        libraryRepository = libraryRepository,
        audibleRepository = audibleRepository,
        torBoxRepository = torBoxRepository,
        realDebridRepository = realDebridRepository,
        tokenProvider = tokenProvider,
        appContext = appContext,
    )
    private val downloadCoordinator = BookDetailDownloadCoordinator(
        scope = viewModelScope,
        uiState = _uiState,
        libraryRepository = libraryRepository,
        audibleRepository = audibleRepository,
        torBoxRepository = torBoxRepository,
        realDebridRepository = realDebridRepository,
        tokenProvider = tokenProvider,
        userSettingsDao = userSettingsDao,
        downloadNetworkPolicy = downloadNetworkPolicy,
        appContext = appContext,
        downloadQueueController = downloadQueueController,
    )
    private val metadataEditor = BookDetailMetadataEditor(
        scope = viewModelScope,
        uiState = _uiState,
        artworkStore = artworkStore,
        libraryRepository = libraryRepository,
        onMetadataSaved = { updated ->
            beginSourceSearch { generation ->
                searchSources(updated, generation = generation)
            }
        },
    )
    private val linkedEditionController = BookDetailLinkedEditionController(
        scope = viewModelScope,
        uiState = _uiState,
        libraryRepository = libraryRepository,
    )

    private var streamJob: Job? = null
    private var streamGeneration = 0L
    private var overrideWriteJob: Job? = null
    private var progressJob: Job? = null
    private var chapterCountJob: Job? = null
    private var overrideWriteGeneration = 0L
    private var sourceSearchJob: Job? = null
    private var loadedItemId: Long? = null
    private var sourceSearchGeneration = 0L

    init {
        audiobookPlaybackCoordinator.initialize()
        viewModelScope.launch {
            _uiState.map { it.item?.id }.distinctUntilChanged().collect { id ->
                _uiState.update { it.copy(isPlayNextPick = id != null && id == upNextPreferences.explicitNextId) }
            }
        }
        // Re-evaluated whenever the row changes, and when this book's download
        // lock is released: a transfer writes its final row while still
        // holding the lock, so the row change alone saw it as busy (WAR-53).
        viewModelScope.launch {
            combine(
                _uiState.map { it.item }.distinctUntilChanged(),
                DebridDownloadLocks.held,
            ) { item, held -> item to (item?.id?.let { it in held } == true) }
                .distinctUntilChanged()
                .collectLatest { (item, _) ->
                    val bytes = item?.takeIf { it.id > 0 }?.let { downloadRemover.removableBytes(it) }
                    _uiState.update { it.copy(removableDownloadBytes = bytes) }
                }
        }
        // "Set up a source" opens Sources over this page. Once one is switched
        // on, search again so Back lands on results rather than the same prompt.
        viewModelScope.launch {
            scraperConfigRepository.observeActive()
                .map { it.isNotEmpty() }
                .distinctUntilChanged()
                .collect { hasSources -> if (hasSources && _uiState.value.noSourcesConfigured) retrySourceSearch() }
        }
    }

    fun requestRemoveDownload() {
        if (_uiState.value.removableDownloadBytes == null) return
        _uiState.update { it.copy(showRemoveDownloadConfirmation = true) }
    }

    fun dismissRemoveDownload() {
        _uiState.update { it.copy(showRemoveDownloadConfirmation = false) }
    }

    fun confirmRemoveDownload() {
        val itemId = _uiState.value.item?.id?.takeIf { it > 0 } ?: return
        _uiState.update { it.copy(showRemoveDownloadConfirmation = false, isRemovingDownload = true) }
        viewModelScope.launch {
            val result = downloadRemover.remove(itemId)
            val refreshed = libraryRepository.getById(itemId)
            _uiState.update { state ->
                state.copy(
                    isRemovingDownload = false,
                    item = refreshed ?: state.item,
                    // No longer "your downloaded copy": the book now plays
                    // from the debrid source it came from.
                    settledSource = if (result is DownloadRemovalResult.Removed) {
                        SettledSourcePolicy.reason(refreshed)
                    } else {
                        state.settledSource
                    },
                    sourceActionError = null,
                    sourceActionMessage = when (result) {
                        is DownloadRemovalResult.Removed ->
                            "Download removed. ${StorageFormatting.formatFileSize(result.bytesFreed)} freed."
                        else -> null
                    },
                ).let {
                    if (result is DownloadRemovalResult.Removed) it
                    else it.copy(sourceActionError = removalFailureMessage(result))
                }
            }
        }
    }

    private fun removalFailureMessage(result: DownloadRemovalResult): String = when (result) {
        is DownloadRemovalResult.Failed -> result.message
        is DownloadRemovalResult.Refused -> when (result.reason) {
            DownloadRemovalEligibility.Busy -> "This book is downloading. Remove it once the download stops."
            else -> "This book's files can't be removed here."
        }
        is DownloadRemovalResult.Removed -> ""
    }

    /**
     * Load an existing library item by ID, then search active scrapers
     * for sources matching this book.
     */
    fun loadItem(itemId: Long) {
        viewModelScope.launch {
            stopLoadedItemObservers()
            val shownItem = _uiState.value.item
            val previousItemId = loadedItemId
            loadedItemId = itemId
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
            val item = itemId.takeIf { it != SelectedItemHolder.CATALOGUE_ITEM_ID }
                ?.let { libraryRepository.getById(it) }
            if (item != null) {
                val mediaFilter = selectedItemHolder.searchMediaFilter
                selectedItemHolder.searchMediaFilter = null // consume
                val targetMediaType = parseTargetMediaType(mediaFilter) ?: item.mediaType
                _uiState.update { it.copy(
                    item = item,
                    isLoading = false,
                    deliveryOverride = parseDeliveryOverride(item.audiobookDeliveryOverride),
                ) }
                observeLoadedItem(item.id)
                downloadCoordinator.autoResumeDownload(item, manual = false)
                startSourceSearch(item, targetMediaType)
                return@launch
            }

            // 2. Fall back to the shared holder (search result, not yet in library)
            val pendingItem = pendingCatalogueItem(
                handedOver = selectedItemHolder.item,
                shown = shownItem,
                shownForItemId = previousItemId,
                requestedItemId = itemId,
            )
            if (pendingItem != null) {
                selectedItemHolder.item = null // consume
                val mediaFilter = selectedItemHolder.searchMediaFilter
                selectedItemHolder.searchMediaFilter = null // consume
                val targetMediaType = parseTargetMediaType(mediaFilter) ?: pendingItem.mediaType
                val savedPendingItem = findSavedLibraryItem(pendingItem)
                _uiState.update { it.copy(
                    item = savedPendingItem ?: pendingItem,
                    isLoading = false,
                    deliveryOverride = parseDeliveryOverride(
                        (savedPendingItem ?: pendingItem).audiobookDeliveryOverride,
                    ),
                ) }
                if (savedPendingItem != null) {
                    observeLoadedItem(savedPendingItem.id)
                    downloadCoordinator.autoResumeDownload(savedPendingItem, manual = false)
                }
                startSourceSearch(savedPendingItem ?: pendingItem, targetMediaType)
                return@launch
            }

            // 3. Nothing found
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    /** "Play next": queue this book after the one playing now, or take it off again. */
    fun togglePlayNext() {
        val id = _uiState.value.item?.id?.takeIf { it > 0 } ?: return
        val picked = upNextPreferences.explicitNextId == id
        upNextPreferences.explicitNextId = if (picked) null else id
        _uiState.update { it.copy(isPlayNextPick = !picked) }
        snackbarController.show(if (picked) "Removed from Play next" else "Plays after the current book")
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
                _uiState.update { it.copy(
                    sources = emptyList(),
                    sourcesLoading = false,
                    settledSource = settled,
                ) }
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
     * Run all active scrapers against this book's title to populate the Sources
     * section. The author and trust score order the results. Each scraper publishes
     * its own row as soon as it finishes so a slow provider does not hide the others.
     */
    private suspend fun searchSources(
        item: LibraryItemEntity,
        targetMediaType: MediaType = item.mediaType,
        generation: Long,
    ) {
        if (!isCurrentSearch(generation, sourceSearchGeneration)) return
        _uiState.update { it.copy(
            sources = emptyList(),
            sourcesLoading = true,
            settledSource = null,
            noSourcesConfigured = false,
        ) }
        val activeScrapers = scraperConfigRepository.observeActive().first()
        if (!isCurrentSearch(generation, sourceSearchGeneration)) return
        _uiState.update { it.copy(
            sources = SourceSearchProgress.placeholders(activeScrapers.map { it.name }),
            sourcesLoading = activeScrapers.isNotEmpty(),
            settledSource = null,
            noSourcesConfigured = activeScrapers.isEmpty(),
        ) }
        if (activeScrapers.isEmpty()) return

        coroutineScope {
            activeScrapers.forEach { scraper ->
                launch {
                    val result = withTimeoutOrNull(SCRAPER_SEARCH_TIMEOUT_MS) {
                        scraperEngine.search(
                            scraper,
                            query = item.title,
                            title = item.title,
                            author = item.author,
                        )
                    }
                    result?.rethrowIfCancelled()
                    if (!isCurrentSearch(generation, sourceSearchGeneration)) return@launch
                    val sourceResult = result?.fold(
                        onSuccess = { items ->
                            val filtered = items.filter { it.mediaType == targetMediaType }
                            val state = _uiState.value
                            SourceResult(
                                scraperName = scraper.name,
                                items = SourceTrustMapper.rank(
                                    target = item,
                                    items = SourceTrustMapper.collapseDuplicates(filtered),
                                    torBoxEnabled = state.torBoxEnabled,
                                    realDebridEnabled = state.realDebridEnabled,
                                ),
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
        downloadCoordinator.autoResumeDownloads(_uiState.value.sources)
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

    fun streamRecommended() {
        val state = _uiState.value
        val item = state.item ?: return
        if (item.mediaType != MediaType.AUDIOBOOK) return

        // No source list to rank because the search was skipped: the row itself
        // holds the settled source, and the coordinator already prefers a local
        // copy over the stream handle attached to it.
        if (state.settledSource != null && state.sources.isEmpty()) {
            runStream(AudiobookSourceOperationIdentity.key(item)) {
                val streamItem = streamCoordinator.clearReadyStatusForStream(item)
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
                val streamItem = streamCoordinator.clearReadyStatusForStream(item)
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
            _uiState.update { it.copy(
                streamResolvingSourceId = null,
                failedStreamSource = item,
                sourceActionError = AudiobookStreamResult.NoPlayableAudio.toUserMessage(),
            ) }
            return
        }

        val resolvingKey = AudiobookSourceOperationIdentity.key(downloadable)
        runStream(resolvingKey) {
            val chapterTitles = audibleRepository.fetchChaptersForItem(item)
            val prepared = streamCoordinator.prepareMagnetForDebridStream(downloadable)
            if (prepared != null) {
                audiobookPlaybackCoordinator.playExact(
                    streamCoordinator.clearReadyStatusForStream(prepared),
                    chapterTitles,
                )
            } else {
                AudiobookPlaybackResult.Failed(
                    AudiobookStreamResult.ResolutionFailed(
                        streamCoordinator.debridStreamFailureMessage(),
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
                val streamItem = streamCoordinator.clearReadyStatusForStream(exact)
                val chapterTitles = audibleRepository.fetchChaptersForItem(_uiState.value.item ?: streamItem)
                audiobookPlaybackCoordinator.playExact(streamItem, chapterTitles)
            }
            return
        }

        runStream(AudiobookSourceOperationIdentity.key(exact)) {
            val chapterTitles = audibleRepository.fetchChaptersForItem(_uiState.value.item ?: exact)
            val prepared = streamCoordinator.prepareMagnetForDebridStream(exact)
            if (prepared != null) {
                audiobookPlaybackCoordinator.playExact(
                    streamCoordinator.clearReadyStatusForStream(prepared),
                    chapterTitles,
                )
            } else {
                AudiobookPlaybackResult.Failed(
                    AudiobookStreamResult.ResolutionFailed(
                        if (DownloadSourcePolicy.isMagnetUrl(exact.remoteUrl)) {
                            streamCoordinator.debridStreamFailureMessage()
                        } else {
                            "This source cannot be streamed. Use Add & Download instead."
                        },
                    ),
                )
            }
        }
    }

    fun downloadSource(source: LibraryItemEntity) {
        downloadCoordinator.addSource(source)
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
        _uiState.update { it.copy(
            item = updatedItem,
            deliveryOverride = value,
            sourceActionError = null,
        ) }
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
                    _uiState.update { it.copy(
                        item = item.copy(audiobookDeliveryOverride = previousValue?.storageValue),
                        deliveryOverride = previousValue,
                        sourceActionError = "Unable to save audiobook delivery preference. Try again.",
                    ) }
                }
            }
        }
    }

    fun cancelStreamPreparation() {
        streamGeneration++
        streamJob?.cancel()
        _uiState.update { it.copy(streamResolvingSourceId = null, sourceActionMessage = "Stream preparation cancelled", sourceActionError = null) }
    }

    private fun runStream(
        operationKey: String,
        play: suspend () -> AudiobookPlaybackResult,
    ) {
        val generation = ++streamGeneration
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            _uiState.update { it.copy(
                streamResolvingSourceId = operationKey,
                sourceActionMessage = "Finding a playable audio link…",
                failedStreamSource = null,
                sourceActionError = null,
            ) }
            try {
                when (val result = play()) {
                    AudiobookPlaybackResult.Started -> if (generation == streamGeneration) {
                        _uiState.update { it.copy(
                            sourceActionMessage = null,
                            sourceActionError = null,
                            failedStreamSource = null,
                        ) }
                    }
                    is AudiobookPlaybackResult.DownloadRequired -> if (generation == streamGeneration) {
                        _uiState.update { it.copy(
                            failedStreamSource = result.source,
                            sourceActionMessage = null,
                            sourceActionError = "This audiobook is set to download/local first. Download it or choose Stream first.",
                        ) }
                    }
                    is AudiobookPlaybackResult.Failed -> if (generation == streamGeneration) {
                        val failedSource = findSourceByOperationKey(operationKey) ?: _uiState.value.item
                        _uiState.update { it.copy(
                            failedStreamSource = failedSource,
                            sourceActionMessage = null,
                            sourceActionError = streamErrorMessage(result.reason),
                        ) }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (generation == streamGeneration) {
                    _uiState.update { it.copy(
                        failedStreamSource = findSourceByOperationKey(operationKey) ?: it.item,
                        sourceActionError = "Unable to start audiobook playback. Try again.",
                    ) }
                }
            } finally {
                if (generation == streamGeneration && _uiState.value.streamResolvingSourceId == operationKey) {
                    _uiState.update { it.copy(streamResolvingSourceId = null) }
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

    fun stopPlayback() {
        playerManager.stop()
    }

    // ── Metadata editor ────────────────────────────────────────

    fun openMetadataEditor() = metadataEditor.open()

    fun dismissMetadataEditor() = metadataEditor.dismiss()

    fun pickArtwork(uri: Uri) = metadataEditor.pickArtwork(uri)

    fun updateMetadataDraft(form: MetadataEditForm) = metadataEditor.updateDraft(form)

    fun saveMetadata() = metadataEditor.save()

    // ── Library save / enrichment ──────────────────────────────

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

            _uiState.update { it.copy(
                item = enrichedItem,
                sourceActionMessage = null,
                sourceActionError = null,
            ) }
            if (existing == null) {
                snackbarController.show("Added to library")
            }
            markMatchingSource(_uiState, enrichedItem)
            observeLoadedItem(enrichedItem.id)
            if (shouldAttemptDownload) {
                _uiState.update { it.copy(sourceActionMessage = "Starting download...") }
                downloadCoordinator.addSource(enrichedItem)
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
                                                    item.copy(coverUrl = coverUrl).keepingSourceQuality(item)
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

    // ── Download delegation ────────────────────────────────────

    fun addSource(target: LibraryItemEntity) = downloadCoordinator.addSource(target)

    fun chooseDebridFile(file: DebridDownloadableFile) = downloadCoordinator.chooseDebridFile(file)

    fun retryPendingDownload() = downloadCoordinator.retryPendingDownload()

    fun confirmPendingDownload() = downloadCoordinator.confirmPendingDownload()

    fun dismissPendingDownload() = downloadCoordinator.dismissPendingDownload()

    // ── Linked editions ────────────────────────────────────────

    fun openEditionPicker() = linkedEditionController.openPicker()

    fun dismissEditionPicker() = linkedEditionController.dismissPicker()

    fun linkEdition(otherItemId: Long) = linkedEditionController.link(otherItemId)

    fun unlinkEdition(otherItemId: Long) = linkedEditionController.unlink(otherItemId)

    // ── Observers ──────────────────────────────────────────────

    private fun observeLoadedItem(itemId: Long) {
        observeChapterCount(itemId)
        downloadCoordinator.observeDownloadState(itemId)
        observeReadingProgress(itemId)
        linkedEditionController.observe(itemId)
    }

    private fun stopLoadedItemObservers() {
        chapterCountJob?.cancel()
        progressJob?.cancel()
        downloadCoordinator.stopObserving()
        linkedEditionController.stop()
    }

    private fun observeChapterCount(itemId: Long) {
        chapterCountJob?.cancel()
        chapterCountJob = viewModelScope.launch {
            chapterRepository.observe(itemId).collect { chapters ->
                _uiState.update { it.copy(chapterCount = chapters.size) }
            }
        }
    }

    /**
     * Read-only mirror of the shared progress row, so the primary action can say
     * how far in you are. Nothing here writes progress — playback and the reader
     * remain its only authors.
     */
    private fun observeReadingProgress(itemId: Long) {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            libraryRepository.observeProgress(itemId).collect { progress ->
                _uiState.update { it.copy(
                    readingProgress = progress?.progress?.toFloat()?.coerceIn(0f, 1f),
                    isCompleted = progress?.isCompleted == true,
                ) }
            }
        }
    }

    // ── Source-item hydration ──────────────────────────────────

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

    private fun LibraryItemEntity.matchesSourceItem(other: LibraryItemEntity): Boolean {
        return source == other.source &&
            sourceId == other.sourceId &&
            title == other.title &&
            author == other.author &&
            remoteUrl == other.remoteUrl
    }

    internal companion object {
        private const val SCRAPER_SEARCH_TIMEOUT_MS = 15_000L

        /**
         * The holder hands a catalogue result over once and is then cleared. Coming
         * back to the same detail entry (re-selecting its tab, or returning from
         * Sources) loads the same id again, so the book already shown is reused
         * instead of the page turning into "Book not found".
         */
        fun pendingCatalogueItem(
            handedOver: LibraryItemEntity?,
            shown: LibraryItemEntity?,
            shownForItemId: Long?,
            requestedItemId: Long,
        ): LibraryItemEntity? = handedOver ?: shown?.takeIf { shownForItemId == requestedItemId }
    }
}
