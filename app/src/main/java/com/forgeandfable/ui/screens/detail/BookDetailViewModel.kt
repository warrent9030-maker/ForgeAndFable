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
import com.forgeandfable.domain.player.DebridStreamPreparation
import com.forgeandfable.domain.player.DebridStreamPreparationMessages
import com.forgeandfable.domain.player.DebridStreamPreparer
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.toUserMessage
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.domain.search.isCurrentSearch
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    private val streamPreparer: DebridStreamPreparer,
    @ApplicationContext
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookDetailUiState())
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()
    private val sourceSearchCoordinator = SourceSearchCoordinator(scraperEngine)
    val playbackState = playerManager.playbackState

    private val streamCoordinator = BookDetailDebridStreamCoordinator(
        uiState = _uiState,
        libraryRepository = libraryRepository,
        audibleRepository = audibleRepository,
        torBoxRepository = torBoxRepository,
        realDebridRepository = realDebridRepository,
        tokenProvider = tokenProvider,
        streamPreparer = streamPreparer,
        appContext = appContext,
    )
    private val cacheProbe = BookDetailCacheProbe(torBoxRepository)
    private val coverArtEnricher = CoverArtEnricher(lookup = { title, author, region ->
        audibleRepository.search(title, author, region)
    })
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
        onStreamFileChosen = { chosen -> streamSource(chosen) },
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
    private var coverSearchJob: Job? = null
    private var sourceSearchGeneration = 0L
    private var sourceSearchMediaType: MediaType? = null
    private var cacheProbeJob: Job? = null

    init {
        audiobookPlaybackCoordinator.initialize()
    }

    /**
     * Load an existing library item by ID, then search active scrapers
     * for sources matching this book.
     */
    fun loadItem(itemId: Long) {
        viewModelScope.launch {
            stopLoadedItemObservers()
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
            val pendingItem = selectedItemHolder.item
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
        sourceSearchMediaType = targetMediaType
        _uiState.update { it.copy(sourceQuery = "") }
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
        coverSearchJob?.cancel()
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
        val defaultQuery = listOf(item.title.trim(), item.author.trim().takeIf { it.isNotEmpty() })
            .filterNotNull().joinToString(" ")
        val query = _uiState.value.sourceQuery.trim().takeIf { it.isNotEmpty() } ?: defaultQuery
        _uiState.update { it.copy(
            sources = emptyList(),
            sourcesLoading = true,
            sourceQuery = query,
            settledSource = null,
        ) }
        val activeScrapers = scraperConfigRepository.observeActive().first()
        if (!isCurrentSearch(generation, sourceSearchGeneration)) return
        _uiState.update { it.copy(
            sources = SourceSearchProgress.placeholders(activeScrapers.map { it.name }),
            sourcesLoading = activeScrapers.isNotEmpty(),
            settledSource = null,
        ) }
        if (activeScrapers.isEmpty()) return

        coroutineScope {
            activeScrapers.forEach { scraper ->
                launch {
                    val result = sourceSearchCoordinator.search(
                        config = scraper,
                        title = item.title,
                        author = item.author,
                        mediaType = targetMediaType,
                        queryOverride = query.takeIf { it != defaultQuery },
                    )
                    if (!isCurrentSearch(generation, sourceSearchGeneration)) return@launch
                    val sourceResult = result?.fold(
                        onSuccess = { outcome ->
                            val filtered = outcome.items.filter { it.mediaType == targetMediaType }
                            val state = _uiState.value
                            SourceResult(
                                scraperName = scraper.name,
                                items = SourceTrustMapper.rank(
                                    target = item,
                                    items = SourceTrustMapper.collapseDuplicates(filtered),
                                    torBoxEnabled = state.torBoxEnabled,
                                    realDebridEnabled = state.realDebridEnabled,
                                    cacheAvailability = state.cacheAvailability,
                                ),
                                usedFallback = outcome.usedFallback,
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
        probeCacheAvailability(generation)
        coverSearchJob = viewModelScope.launch(Dispatchers.IO) {
            if (!isCurrentSearch(generation, sourceSearchGeneration)) return@launch
            enrichCoverArt(_uiState.value.sources, generation)
        }
    }

    /**
     * Asks the providers which of the magnets on screen they already hold, then
     * lets ranking re-run against the answer.
     *
     * An uncached magnet costs the same multi-minute provider download whether
     * the user goes on to stream it or to download it, so knowing this *before*
     * a source is chosen is the only thing that actually avoids the wait. The
     * check used to run inside stream preparation instead, after the source was
     * already picked, where the answer could no longer change anything.
     */
    private fun probeCacheAvailability(generation: Long) {
        cacheProbeJob?.cancel()
        cacheProbeJob = viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            val candidates = state.sources.flatMap { it.items }
            if (candidates.isEmpty()) return@launch
            _uiState.update { it.copy(isProbingCache = true) }
            try {
                val availability = cacheProbe.probe(
                    candidates = candidates,
                    torBoxEnabled = state.torBoxEnabled,
                )
                if (!isCurrentSearch(generation, sourceSearchGeneration)) return@launch
                // Merged, not replaced: a later partial probe must not drop
                // answers an earlier one already established.
                _uiState.update { it.copy(
                    cacheAvailability = it.cacheAvailability + availability,
                    isProbingCache = false,
                ) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // A failed probe leaves every source "unknown", which ranks
                // ahead of known-uncached and behind known-cached. Degraded,
                // not broken.
                if (isCurrentSearch(generation, sourceSearchGeneration)) {
                    _uiState.update { it.copy(isProbingCache = false) }
                }
            }
        }
    }

    fun retrySourceSearch() {
        val item = _uiState.value.item ?: return
        beginSourceSearch { generation ->
            searchSources(item, sourceSearchMediaType ?: item.mediaType, generation)
        }
    }

    fun setSourceQuery(query: String) {
        _uiState.update { it.copy(sourceQuery = query) }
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
            cacheAvailability = state.cacheAvailability,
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
            cacheAvailability = state.cacheAvailability,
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
        runStream(resolvingKey, cancellable = true) {
            val chapterTitles = audibleRepository.fetchChaptersForItem(item)
            playPreparation(streamCoordinator.prepareMagnetForDebridStream(downloadable), chapterTitles)
        }
    }

    /**
     * Turns a typed preparation outcome into a playback result.
     *
     * Each outcome carries its own message and its own answer to "would trying
     * again help", instead of the single "tap Stream again in a moment" that
     * every failure used to collapse into.
     */
    private suspend fun playPreparation(
        preparation: DebridStreamPreparation,
        chapterTitles: List<com.forgeandfable.domain.player.PlayerChapter>,
    ): AudiobookPlaybackResult = when (preparation) {
        is DebridStreamPreparation.Ready -> audiobookPlaybackCoordinator.playExact(
            streamCoordinator.clearReadyStatusForStream(preparation.item),
            chapterTitles,
        )
        is DebridStreamPreparation.NeedsFileChoice -> {
            offerStreamFileChoice(preparation)
            AudiobookPlaybackResult.Failed(
                AudiobookStreamResult.ResolutionFailed(
                    DebridStreamPreparationMessages.message(preparation),
                ),
                retryable = false,
            )
        }
        else -> AudiobookPlaybackResult.Failed(
            AudiobookStreamResult.ResolutionFailed(
                DebridStreamPreparationMessages.message(
                    preparation,
                    elapsedMillis = (preparation as? DebridStreamPreparation.PreparingInBackground)
                        ?.let { System.currentTimeMillis() - it.startedAt },
                ),
            ),
            retryable = DebridStreamPreparationMessages.allowsRetry(preparation),
        )
    }

    /** Hands a multi-file torrent to the same picker the download path uses. */
    private suspend fun offerStreamFileChoice(preparation: DebridStreamPreparation.NeedsFileChoice) {
        downloadCoordinator.showStreamFileChoice(
            item = preparation.item,
            torrentId = preparation.torrentId,
            provider = preparation.provider,
        )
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

        runStream(AudiobookSourceOperationIdentity.key(exact), cancellable = true) {
            val chapterTitles = audibleRepository.fetchChaptersForItem(_uiState.value.item ?: exact)
            playPreparation(streamCoordinator.prepareMagnetForDebridStream(exact), chapterTitles)
        }
    }

    /**
     * Calls off an in-flight stream preparation and clears what it wrote.
     *
     * Only offered while the preparation is still in the foreground window.
     * Once it has been handed to the background worker, cancelling would throw
     * away provider progress that costs nothing to keep.
     */
    fun cancelStreamResolution() {
        val state = _uiState.value
        if (state.streamResolvingSourceId == null) return
        streamJob?.cancel()
        streamGeneration++
        viewModelScope.launch {
            streamCoordinator.cancelPreparation()
            _uiState.update { it.copy(
                streamResolvingSourceId = null,
                sourceActionMessage = null,
                sourceActionError = null,
                streamPrepareStartedAt = null,
                canCancelStreamResolution = false,
            ) }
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
        cancellable: Boolean = false,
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
                canCancelStreamResolution = cancellable,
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
                            // Retry is offered only where the same tap could
                            // work. A dead torrent gets the reason and no button.
                            failedStreamSource = failedSource.takeIf { _ -> result.retryable },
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
                        // Cleared here too. Every other exit cleared it, so an
                        // exception mid-poll was the one path that left
                        // "Waiting for TorBox..." sitting next to an error.
                        sourceActionMessage = null,
                        sourceActionError = "Unable to start audiobook playback. Try again.",
                    ) }
                }
            } finally {
                if (generation == streamGeneration && _uiState.value.streamResolvingSourceId == operationKey) {
                    _uiState.update { it.copy(
                        streamResolvingSourceId = null,
                        canCancelStreamResolution = false,
                    ) }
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

    private suspend fun enrichCoverArt(sourceResults: List<SourceResult>, generation: Long) {
        coverArtEnricher.enrich(
            sourceResults = sourceResults,
            priority = { candidate -> _uiState.value.item?.let { SourceTrustMapper.score(it, candidate) } ?: 0 },
            isCurrent = { isCurrentSearch(generation, sourceSearchGeneration) },
        ) { updates ->
            if (!isCurrentSearch(generation, sourceSearchGeneration)) return@enrich
            _uiState.update { state ->
                state.copy(sources = state.sources.map { sourceResult ->
                    val relevant = updates.filter { it.scraperName == sourceResult.scraperName }
                    if (relevant.isEmpty()) sourceResult else sourceResult.copy(items = sourceResult.items.map { item ->
                        relevant.firstOrNull { it.sourceItem.matchesSourceItem(item) && item.coverUrl.isNullOrBlank() }
                            ?.let { item.copy(coverUrl = it.coverUrl).keepingSourceQuality(item) } ?: item
                    })
                })
            }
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

    private companion object {
    }
}
