package com.forgeandfable.ui.screens.detail

import android.content.Context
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
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.RealDebridSourceIdentity
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.model.TorBoxSourceIdentity
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.ui.screens.settings.DebridDownloadProviderSelection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject

data class SourceResult(
    val scraperName: String,
    val items: List<LibraryItemEntity>,
    val error: String? = null,
)

data class BookDetailUiState(
    val item: LibraryItemEntity? = null,
    val isLoading: Boolean = true,
    val metadataEditForm: MetadataEditForm? = null,
    val metadataEditError: String? = null,
    val isSavingMetadata: Boolean = false,
    val sources: List<SourceResult> = emptyList(),
    val sourcesLoading: Boolean = false,
    val sourceAddingId: String? = null,
    val pendingFiles: List<DebridDownloadableFile> = emptyList(),
    val pendingLibraryItemId: Long? = null,
    val pendingTorrentId: String? = null,
    val downloadProgress: Float? = null,
    val sourceActionMessage: String? = null,
    val sourceActionError: String? = null,
    val torBoxEnabled: Boolean = true,
    val realDebridEnabled: Boolean = false,
    /** Persisted chapter count for the loaded audiobook; 0 if none detected. */
    val chapterCount: Int = 0,
    val pendingDownloadConfirmation: LibraryItemEntity? = null,
    val pendingDownloadIsRetry: Boolean = false,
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
    private val chapterRepository: ChapterRepository,
    private val selectedItemHolder: SelectedItemHolder,
    private val snackbarController: SnackbarController,
    @ApplicationContext
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookDetailUiState())
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()
    val playbackState = playerManager.playbackState
    private val autoResumingItemIds = mutableSetOf<Long>()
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
            _uiState.value = BookDetailUiState(
                isLoading = true,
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
                )
                observeChapterCount(item.id)
                autoResumeDownload(item, manual = false)
                searchSources(item, targetMediaType)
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
                )
                if (savedPendingItem != null) {
                    observeChapterCount(savedPendingItem.id)
                    autoResumeDownload(savedPendingItem, manual = false)
                }
                searchSources(savedPendingItem ?: pendingItem, targetMediaType)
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

    /**
     * Run all active scrapers against this book's title + author
     * to populate the Sources section.
     */
    private suspend fun searchSources(item: LibraryItemEntity, targetMediaType: MediaType = item.mediaType) {
        _uiState.value = _uiState.value.copy(sourcesLoading = true)

        val activeScrapers = scraperConfigRepository.observeActive().first()
        val query = listOfNotNull(
            item.title,
            item.author.takeIf { it.isNotBlank() },
        ).joinToString(" ")

        val sourceResults = coroutineScope {
            activeScrapers.map { scraper ->
                async {
                    val result = withTimeoutOrNull(SCRAPER_SEARCH_TIMEOUT_MS) {
                        scraperEngine.search(scraper, query)
                    }
                    result?.fold(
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
                        }
                    ) ?: SourceResult(
                        scraperName = scraper.name,
                        items = emptyList(),
                        error = "Search timed out. Try again later.",
                    )
                }
            }.awaitAll()
        }

        val hydratedSourceResults = sourceResults.map { sourceResult ->
            sourceResult.copy(
                items = sourceResult.items.map { sourceItem ->
                    hydrateSourceItem(sourceItem)
                },
            )
        }

        _uiState.value = _uiState.value.copy(
            sources = hydratedSourceResults.sortedWith(sourceResultComparator(item)),
            sourcesLoading = false,
        )
        autoResumeDownloads(hydratedSourceResults)

        viewModelScope.launch(Dispatchers.IO) {
            enrichCoverArt(hydratedSourceResults)
        }
    }

    fun retrySourceSearch() {
        val item = _uiState.value.item ?: return
        viewModelScope.launch {
            searchSources(item)
        }
    }

    fun playDownloadedItem() {
        val item = _uiState.value.item ?: return
        val urls = playbackUrls(item)
        if (urls.isEmpty()) return
        if (item.mediaType != MediaType.AUDIOBOOK) return
        viewModelScope.launch {
            val audibleChapters = audibleRepository.fetchChaptersForItem(item)
            playerManager.loadAndPlay(
                urls = urls,
                title = item.title,
                author = item.author,
                coverUrl = item.coverUrl,
                seekToMs = libraryRepository.getProgress(item.id)?.positionMs ?: 0L,
                libraryItemId = item.id,
                chapterTitles = audibleChapters,
                partDurationsMs = partDurations(item),
            )
        }
    }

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
        _uiState.value = _uiState.value.copy(
            metadataEditForm = null,
            metadataEditError = null,
        )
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
                description = metadata.description,
                seriesName = metadata.seriesName,
                seriesNumber = metadata.seriesNumber,
            )

            if (updated.id > 0L) {
                libraryRepository.updateMetadata(
                    id = updated.id,
                    title = updated.title,
                    author = updated.author,
                    description = updated.description,
                    seriesName = updated.seriesName,
                    seriesNumber = updated.seriesNumber,
                )
            }

            _uiState.value = _uiState.value.copy(
                item = updated,
                metadataEditForm = null,
                metadataEditError = null,
                isSavingMetadata = false,
            )
            searchSources(updated)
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
        val needsDescription = item.description.isBlank()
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
        val downloading = prepareDirectTorBoxItem(item).copy(
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        val newId = upsertLibraryItem(downloading)
        val savedItem = downloading.copy(id = newId)
        markMatchingSource(savedItem)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(savedItem),
            sourceAddingId = savedItem.sourceId,
            pendingFiles = emptyList(),
            pendingLibraryItemId = null,
            pendingTorrentId = null,
            downloadProgress = 0f,
            sourceActionMessage = "Downloading ${directTorBoxFileName(savedItem)}",
            sourceActionError = null,
        )

        val token = tokenProvider.getToken().orEmpty()
        if (token.isBlank()) {
            markDownloadFailed(savedItem, "Add your TorBox API key in Settings before downloading.")
            return
        }

        val audioParts = TorBoxAudioParts.decode(savedItem.torBoxAudioParts)
        if (audioParts.size >= 2) {
            downloadGroupedTorBoxAudioParts(
                savedItem = savedItem,
                parts = audioParts,
                token = token,
                sourceType = TorBoxSourceType.fromSourceId(item.torBoxRequestSourceId(savedItem)),
            )
            return
        }

        val resolvedUrl = torBoxRepository.resolveDownloadUrl(
            token = token,
            sourceType = TorBoxSourceType.fromSourceId(item.torBoxRequestSourceId(savedItem)),
            itemId = savedItem.torBoxTorrentId,
            fileId = savedItem.torBoxFileId,
            remoteUrl = savedItem.remoteUrl,
        ).getOrElse { error ->
            markDownloadFailed(savedItem, error.message ?: "Failed to request TorBox download URL")
            return
        }

        appStorageDownloader.downloadToAppStorage(
            url = resolvedUrl.url,
            fileNameHint = directTorBoxFileName(savedItem),
            bearerToken = token,
        ) { progress ->
            _uiState.update { state ->
                state.copy(downloadProgress = progress)
            }
        }.fold(
            onSuccess = { path ->
                val downloaded = savedItem.copy(
                    localFilePath = path,
                    remoteUrl = resolvedUrl.url,
                    downloadStatus = DownloadStatus.DOWNLOADED,
                    downloadError = null,
                )
                libraryRepository.update(downloaded)
                markMatchingSource(downloaded)
                _uiState.value = _uiState.value.copy(
                    item = _uiState.value.item?.mergeDownloadState(downloaded),
                    sourceAddingId = null,
                    downloadProgress = null,
                    sourceActionMessage = "Ready to play",
                    sourceActionError = null,
                )
            },
            onFailure = { error ->
                markDownloadFailed(savedItem, torBoxDownloadFailureMessage(resolvedUrl.requestError, error))
            },
        )
    }

    private suspend fun downloadGroupedTorBoxAudioParts(
        savedItem: LibraryItemEntity,
        parts: List<TorBoxAudioPart>,
        token: String,
        sourceType: TorBoxSourceType,
    ) {
        val downloadedParts = MultipartDownloadResumePolicy.reconcile(
            remoteParts = parts,
            savedParts = TorBoxAudioParts.decode(savedItem.torBoxAudioParts),
            downloadsDirectory = appStorageDownloader.managedDownloadsDirectory,
        ).parts.toMutableList()
        parts.forEachIndexed { index, part ->
                val savedPart = downloadedParts.getOrNull(index)
                if (MultipartDownloadResumePolicy.isValidManagedFile(savedPart?.localPath, appStorageDownloader.managedDownloadsDirectory)) {
                    _uiState.update { state -> state.copy(downloadProgress = ((index + 1f) / parts.size).coerceIn(0f, 1f)) }
                    return@forEachIndexed
                }
                val resolvedUrl = torBoxRepository.resolveDownloadUrl(
                    token = token,
                    sourceType = sourceType,
                    itemId = savedItem.torBoxTorrentId,
                    fileId = part.id,
                    remoteUrl = part.downloadUrl,
                ).getOrElse { error ->
                    val partial = savedItem.copy(torBoxAudioParts = TorBoxAudioParts.encode(downloadedParts))
                    libraryRepository.update(partial)
                    markDownloadFailed(partial, error.message ?: "Failed to request TorBox download URL")
                    return
                }

                appStorageDownloader.downloadToAppStorage(
                    url = resolvedUrl.url,
                    fileNameHint = groupedPartFileName(savedItem, index, part),
                    bearerToken = token,
                ) { progress ->
                    val overall = ((index + progress) / parts.size).coerceIn(0f, 1f)
                    _uiState.update { state ->
                        state.copy(downloadProgress = overall)
                    }
                }.fold(
                    onSuccess = { path ->
                        downloadedParts[index] = part.copy(downloadUrl = resolvedUrl.url, localPath = path)
                        libraryRepository.update(savedItem.copy(torBoxAudioParts = TorBoxAudioParts.encode(downloadedParts)))
                    },
                    onFailure = { error ->
                        markDownloadFailed(
                            savedItem.copy(torBoxAudioParts = TorBoxAudioParts.encode(downloadedParts)),
                            torBoxDownloadFailureMessage(resolvedUrl.requestError, error),
                        )
                        return
                    },
                )
        }

            val paths = downloadedParts.mapNotNull { it.localPath }
            val downloaded = savedItem.copy(
                localFilePath = paths.firstOrNull(),
                localPartPaths = TorBoxAudioParts.encodeLocalPaths(paths),
                torBoxAudioParts = TorBoxAudioParts.encode(downloadedParts),
                downloadStatus = DownloadStatus.DOWNLOADED,
                downloadError = null,
            )
            libraryRepository.update(downloaded)
            markMatchingSource(downloaded)
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(downloaded),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = "Ready to play",
                sourceActionError = null,
            )
    }

    private suspend fun downloadGroupedRealDebridAudioParts(
        savedItem: LibraryItemEntity,
        torrentId: String,
        files: List<RealDebridDownloadableFile>,
    ) {
        val parts = files.toRealDebridAudioParts(DebridAudioProvider.REAL_DEBRID)
        val downloading = savedItem.copy(
            realDebridTorrentId = torrentId,
            realDebridFileId = null,
            mediaType = MediaType.AUDIOBOOK,
            format = parts.distinctFormatOrUnknown(),
            fileSize = parts.sumOf { it.size },
            torBoxAudioParts = DebridAudioParts.encode(parts),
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

        val downloadedParts = MultipartDownloadResumePolicy.reconcile(
            remoteParts = parts,
            savedParts = DebridAudioParts.decode(savedItem.torBoxAudioParts),
            downloadsDirectory = appStorageDownloader.managedDownloadsDirectory,
        ).parts.toMutableList()
        downloadedParts.forEachIndexed { index, part ->
                if (MultipartDownloadResumePolicy.isValidManagedFile(part.localPath, appStorageDownloader.managedDownloadsDirectory)) {
                    _uiState.update { state -> state.copy(downloadProgress = ((index + 1f) / downloadedParts.size).coerceIn(0f, 1f)) }
                    return@forEachIndexed
                }
                val file = files.firstOrNull { it.id == part.id } ?: files[index]
                val resolution = realDebridRepository.resolveGroupedAudioDownloadUrl(torrentId, file).getOrElse { error ->
                    markDownloadFailed(
                        downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)),
                        error.message ?: "Failed to request Real-Debrid download URL",
                    )
                    return
                }
                val fileName = resolution.fileName ?: groupedPartFileName(downloading, index, part)
                appStorageDownloader.downloadToAppStorage(
                    url = resolution.downloadUrl,
                    fileNameHint = fileName,
                ) { progress ->
                    val overall = ((index + progress) / downloadedParts.size).coerceIn(0f, 1f)
                    _uiState.update { state ->
                        state.copy(downloadProgress = overall)
                    }
                }.fold(
                    onSuccess = { path ->
                        downloadedParts[index] = part.copy(
                            downloadUrl = resolution.downloadUrl,
                            localPath = path,
                            size = resolution.fileSize ?: part.size,
                        )
                        libraryRepository.update(downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)))
                    },
                    onFailure = { error ->
                        markDownloadFailed(
                            downloading.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)),
                            error.message ?: "Failed to download file",
                        )
                        return
                    },
                )
        }

            val paths = downloadedParts.mapNotNull { it.localPath }
            val downloaded = downloading.copy(
                localFilePath = paths.firstOrNull(),
                localPartPaths = DebridAudioParts.encodeLocalPaths(paths),
                torBoxAudioParts = DebridAudioParts.encode(downloadedParts),
                downloadStatus = DownloadStatus.DOWNLOADED,
                downloadError = null,
            )
            libraryRepository.update(downloaded)
            markMatchingSource(downloaded)
            _uiState.value = _uiState.value.copy(
                item = _uiState.value.item?.mergeDownloadState(downloaded),
                sourceAddingId = null,
                downloadProgress = null,
                sourceActionMessage = "Ready to play",
                sourceActionError = null,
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

    private fun playbackUrls(item: LibraryItemEntity): List<String> =
        TorBoxAudioParts.decodeLocalPaths(item.localPartPaths)
            .ifEmpty { TorBoxAudioParts.decode(item.torBoxAudioParts).mapNotNull { it.localPath } }
            .ifEmpty { listOfNotNull(item.localFilePath).filter { it.isNotBlank() } }

    /**
     * Per-part durations for [item] (parallel to [playbackUrls]). Only populated
     * for multi-part books; empty for single-file, where book-wide seeking is an
     * identity. Pass-through for [ForgePlayerManager.loadAndPlay].
     */
    private fun partDurations(item: LibraryItemEntity): List<Long> =
        TorBoxAudioParts.decodeLocalDurations(item.localPartDurationsMs)

    /**
     * Observe the persisted chapter count for [itemId] and publish it to the UI
     * state. A cheap pre-play signal that chapter detection succeeded for both
     * single- and multi-file audiobooks.
     */
    private fun observeChapterCount(itemId: Long) {
        viewModelScope.launch {
            chapterRepository.observe(itemId).collect { chapters ->
                _uiState.value = _uiState.value.copy(chapterCount = chapters.size)
            }
        }
    }

    private suspend fun downloadDirectRealDebridLink(item: LibraryItemEntity, remote: String) {
        val downloading = item.copy(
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
            sourceActionMessage = "Downloading ${directTorBoxFileName(downloading)}",
            sourceActionError = null,
        )

        val resolvedUrl = realDebridRepository.unrestrict(remote).getOrElse { error ->
            markDownloadFailed(downloading, error.message ?: "Failed to request Real-Debrid download URL")
            return
        }
        val fileName = resolvedUrl.fileName ?: directTorBoxFileName(downloading)
        val downloadingWithSize = downloading.copy(
            fileSize = resolvedUrl.fileSize ?: downloading.fileSize,
        )
        if (downloadingWithSize != downloading) {
            libraryRepository.update(downloadingWithSize)
        }

        appStorageDownloader.downloadToAppStorage(
            url = resolvedUrl.downloadUrl,
            fileNameHint = fileName,
        ) { progress ->
            _uiState.update { state ->
                state.copy(downloadProgress = progress)
            }
        }.fold(
            onSuccess = { path ->
                val downloaded = downloadingWithSize.copy(
                    localFilePath = path,
                    remoteUrl = resolvedUrl.downloadUrl,
                    downloadStatus = DownloadStatus.DOWNLOADED,
                    downloadError = null,
                )
                libraryRepository.update(downloaded)
                markMatchingSource(downloaded)
                _uiState.value = _uiState.value.copy(
                    item = _uiState.value.item?.mergeDownloadState(downloaded),
                    sourceAddingId = null,
                    downloadProgress = null,
                    sourceActionMessage = "Ready to play",
                    sourceActionError = null,
                )
            },
            onFailure = { error ->
                markDownloadFailed(downloadingWithSize, error.message ?: "Failed to download file")
            },
        )
    }

    private suspend fun downloadTorBoxFile(
        item: LibraryItemEntity,
        torrentId: Int,
        file: TorBoxDownloadableFile,
        sourceType: TorBoxSourceType = TorBoxSourceType.fromSourceId(item.sourceId),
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
        libraryRepository.update(downloading)
        markMatchingSource(downloading)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(downloading),
            sourceAddingId = downloading.sourceId,
            pendingFiles = emptyList(),
            pendingLibraryItemId = null,
            pendingTorrentId = null,
            downloadProgress = 0f,
            sourceActionMessage = "Downloading ${file.name}",
            sourceActionError = null,
        )

        val token = tokenProvider.getToken().orEmpty()
        if (token.isBlank()) {
            markDownloadFailed(downloading, "Add your TorBox API key in Settings before downloading.")
            return
        }

        val resolvedUrl = torBoxRepository.resolveDownloadUrl(
            token = token,
            sourceType = sourceType,
            itemId = torrentId,
            fileId = file.id,
            remoteUrl = file.downloadUrl,
        ).getOrElse { error ->
            markDownloadFailed(downloading, error.message ?: "Failed to request download URL")
            return
        }

        appStorageDownloader.downloadToAppStorage(
            url = resolvedUrl.url,
            fileNameHint = file.name,
            bearerToken = token,
        ) { progress ->
            _uiState.update { state ->
                state.copy(downloadProgress = progress)
            }
        }.fold(
            onSuccess = { path ->
                val downloaded = downloading.copy(
                    localFilePath = path,
                    remoteUrl = resolvedUrl.url,
                    downloadStatus = DownloadStatus.DOWNLOADED,
                    downloadError = null,
                )
                libraryRepository.update(downloaded)
                markMatchingSource(downloaded)
                _uiState.value = _uiState.value.copy(
                    item = _uiState.value.item?.mergeDownloadState(downloaded),
                    sourceAddingId = null,
                    downloadProgress = null,
                    sourceActionMessage = "Ready to play",
                    sourceActionError = null,
                )
            },
            onFailure = { error ->
                markDownloadFailed(downloading, torBoxDownloadFailureMessage(resolvedUrl.requestError, error))
            },
        )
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
        libraryRepository.update(downloading)
        markMatchingSource(downloading)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(downloading),
            sourceAddingId = downloading.sourceId,
            pendingFiles = emptyList(),
            pendingLibraryItemId = null,
            pendingTorrentId = null,
            downloadProgress = 0f,
            sourceActionMessage = "Downloading ${file.name}",
            sourceActionError = null,
        )

        val resolvedUrl = realDebridRepository.resolveDownloadUrl(
            torrentId = torrentId,
            fileId = file.id,
        ).getOrElse { error ->
            markDownloadFailed(downloading, error.message ?: "Failed to request Real-Debrid download URL")
            return
        }
        val resolvedFile = resolvedUrl.file ?: file
        val fileName = resolvedUrl.fileName ?: resolvedFile.name
        val downloadingResolved = downloading.copy(
            realDebridFileId = resolvedFile.id,
            mediaType = resolvedFile.mediaType,
            format = resolvedFile.format,
            fileSize = resolvedUrl.fileSize ?: resolvedFile.size,
        )
        if (downloadingResolved != downloading) {
            libraryRepository.update(downloadingResolved)
            markMatchingSource(downloadingResolved)
        }

        appStorageDownloader.downloadToAppStorage(
            url = resolvedUrl.downloadUrl,
            fileNameHint = fileName,
        ) { progress ->
            _uiState.update { state ->
                state.copy(downloadProgress = progress)
            }
        }.fold(
            onSuccess = { path ->
                val downloaded = downloadingResolved.copy(
                    localFilePath = path,
                    remoteUrl = resolvedUrl.downloadUrl,
                    downloadStatus = DownloadStatus.DOWNLOADED,
                    downloadError = null,
                )
                libraryRepository.update(downloaded)
                markMatchingSource(downloaded)
                _uiState.value = _uiState.value.copy(
                    item = _uiState.value.item?.mergeDownloadState(downloaded),
                    sourceAddingId = null,
                    downloadProgress = null,
                    sourceActionMessage = "Ready to play",
                    sourceActionError = null,
                )
            },
            onFailure = { error ->
                markDownloadFailed(downloadingResolved, error.message ?: "Failed to download file")
            },
        )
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
        val description = target.description.ifBlank { metadata?.description.orEmpty() }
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
            description = target.description.ifBlank { metadata?.description.orEmpty() },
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

        return baseItem.copy(
            title = metadata?.title ?: target.title,
            author = metadata?.author ?: target.author,
            description = target.description.ifBlank { metadata?.description.orEmpty() },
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
        return if (existing != null) {
            libraryRepository.update(item.copy(id = existing.id))
            existing.id
        } else {
            libraryRepository.insert(item.copy(id = 0L))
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

    private fun sourceResultComparator(target: LibraryItemEntity): Comparator<SourceResult> =
        compareByDescending<SourceResult> { sourceResult ->
            sourceResult.items.firstOrNull()?.let { sourceMatchScore(target, it) } ?: Int.MIN_VALUE
        }.thenBy { it.scraperName.lowercase() }

    private fun sourceItemComparator(target: LibraryItemEntity): Comparator<LibraryItemEntity> =
        compareByDescending<LibraryItemEntity> { sourceMatchScore(target, it) }
            .thenBy { it.format.name }
            .thenBy { it.title.lowercase() }

    private fun sourceMatchScore(target: LibraryItemEntity, candidate: LibraryItemEntity): Int =
        SourceTrustMapper.score(target, candidate)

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
        const val TORBOX_POLL_DELAY_MS = 5_000L
        const val REAL_DEBRID_POLL_ATTEMPTS = 12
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
