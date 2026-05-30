package com.forgeandfable.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.download.DownloadNetworkPolicy
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.TorBoxCreateResult
import com.forgeandfable.data.repository.TorBoxDownloadableFile
import com.forgeandfable.data.repository.TorBoxReadiness
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.domain.model.TorBoxSourceIdentity
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.data.remote.auth.TokenProvider
import dagger.hilt.android.lifecycle.HiltViewModel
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
    val pendingFiles: List<TorBoxDownloadableFile> = emptyList(),
    val pendingLibraryItemId: Long? = null,
    val pendingTorrentId: Int? = null,
    val downloadProgress: Float? = null,
    val sourceActionMessage: String? = null,
    val sourceActionError: String? = null,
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
    private val audibleRepository: AudibleRepository,
    private val tokenProvider: TokenProvider,
    private val userSettingsDao: UserSettingsDao,
    private val appStorageDownloader: AppStorageDownloader,
    private val downloadNetworkPolicy: DownloadNetworkPolicy,
    private val playerManager: ForgePlayerManager,
    private val selectedItemHolder: SelectedItemHolder,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookDetailUiState())
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()
    val playbackState = playerManager.playbackState
    private val autoResumingItemIds = mutableSetOf<Long>()

    /**
     * Load an existing library item by ID, then search active scrapers
     * for sources matching this book.
     */
    fun loadItem(itemId: Long) {
        viewModelScope.launch {
            _uiState.value = BookDetailUiState(isLoading = true)

            // 1. Try loading from library (it's a saved item)
            val item = libraryRepository.getById(itemId)
            if (item != null) {
                _uiState.value = _uiState.value.copy(
                    item = item,
                    isLoading = false,
                )
                autoResumeDownload(item, manual = false)
                searchSources(item)
                return@launch
            }

            // 2. Fall back to the shared holder (search result, not yet in library)
            val pendingItem = selectedItemHolder.item
            if (pendingItem != null) {
                selectedItemHolder.item = null // consume
                val savedPendingItem = findSavedLibraryItem(pendingItem)
                _uiState.value = _uiState.value.copy(
                    item = savedPendingItem ?: pendingItem,
                    isLoading = false,
                )
                if (savedPendingItem != null) {
                    autoResumeDownload(savedPendingItem, manual = false)
                }
                searchSources(savedPendingItem ?: pendingItem)
                return@launch
            }

            // 3. Nothing found
            _uiState.value = BookDetailUiState(isLoading = false)
        }
    }

    /**
     * Run all active scrapers against this book's title + author
     * to populate the Sources section.
     */
    private suspend fun searchSources(item: LibraryItemEntity) {
        _uiState.value = _uiState.value.copy(sourcesLoading = true)

        val activeScrapers = scraperConfigRepository.observeActive().first()

        val sourceResults = activeScrapers.map { scraper ->
            val query = listOfNotNull(
                item.title,
                item.author.takeIf { it.isNotBlank() },
            ).joinToString(" ")
            val result = scraperEngine.search(scraper, query)
            result.fold(
                onSuccess = { items ->
                    SourceResult(
                        scraperName = scraper.name,
                        items = items.sortedWith(sourceItemComparator(item)),
                    )
                },
                onFailure = { error ->
                    SourceResult(
                        scraperName = scraper.name,
                        items = emptyList(),
                        error = error.message,
                    )
                },
            )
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

    fun playDownloadedItem() {
        val item = _uiState.value.item ?: return
        val url = item.localFilePath ?: return
        if (item.mediaType != MediaType.AUDIOBOOK) return
        viewModelScope.launch {
            val audibleChapters = audibleRepository.fetchChaptersForItem(item)
            playerManager.loadAndPlay(
                url = url,
                title = item.title,
                author = item.author,
                coverUrl = item.coverUrl,
                seekToMs = libraryRepository.getProgress(item.id)?.positionMs ?: 0L,
                libraryItemId = item.id,
                chapterTitles = audibleChapters,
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

    fun addSource(target: LibraryItemEntity) {
        viewModelScope.launch {
            if (target.shouldResumeDownload()) {
                resumeSavedDownload(target, manual = true)
                return@launch
            }

            val remote = target.remoteUrl
            if (
                remote.isNullOrBlank() &&
                target.torBoxTorrentId == null &&
                !DownloadSourcePolicy.canDirectDownloadTorBoxSource(target)
            ) {
                _uiState.value = _uiState.value.copy(
                    sourceActionError = "This source has no downloadable URL.",
                    sourceActionMessage = null,
                )
                return@launch
            }

            _uiState.value = _uiState.value.copy(
                sourceAddingId = target.sourceId,
                sourceActionError = null,
                sourceActionMessage = "Starting download...",
            )

            if (DownloadSourcePolicy.canDirectDownloadTorBoxSource(target)) {
                downloadDirectTorBoxSource(target)
            } else if (target.torBoxTorrentId != null && !DownloadSourcePolicy.canStartTorBoxDownload(remote)) {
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
                waitForTorBoxAndMaybeDownload(savedItem, fallbackHash = null, manual = true)
            } else if (DownloadSourcePolicy.canStartTorBoxDownload(remote)) {
                val remoteForTorBox = remote.orEmpty()
                val preparedItem = prepareLibraryItem(target, remoteForTorBox)
                val createResult = if (preparedItem.torBoxTorrentId == null) {
                    submitTorBoxTorrent(remoteForTorBox) ?: return@launch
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
            } else {
                _uiState.value = _uiState.value.copy(
                    sourceAddingId = null,
                    downloadProgress = null,
                    sourceActionMessage = null,
                    sourceActionError = DownloadSourcePolicy.TORBOX_ONLY_ERROR,
                )
            }
        }
    }

    fun chooseTorBoxFile(file: TorBoxDownloadableFile) {
        viewModelScope.launch {
            val itemId = _uiState.value.pendingLibraryItemId ?: return@launch
            val torrentId = _uiState.value.pendingTorrentId ?: return@launch
            val item = libraryRepository.getById(itemId) ?: return@launch
            downloadTorBoxFile(item, torrentId, file)
        }
    }

    fun retryPendingDownload() {
        viewModelScope.launch {
            val stateItem = _uiState.value.item ?: return@launch
            val savedItem = stateItem.id.takeIf { it > 0 }?.let { libraryRepository.getById(it) } ?: stateItem
            if (savedItem.shouldResumeDownload()) {
                resumeSavedDownload(savedItem, manual = true)
            } else {
                addSource(savedItem)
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

    private suspend fun waitForTorBoxAndMaybeDownload(
        item: LibraryItemEntity,
        fallbackHash: String? = null,
        manual: Boolean = false,
    ) {
        var currentItem = item
        repeat(TORBOX_POLL_ATTEMPTS) { attempt ->
            val torrentId = currentItem.torBoxTorrentId
            val hash = fallbackHash ?: TorBoxRepository.extractInfoHash(currentItem.remoteUrl.orEmpty())
            val torrentResult = torBoxRepository.fetchTorrent(torrentId, hash)
            val torrent = torrentResult.getOrNull()

            if (torrentResult.isFailure) {
                markDownloadFailed(currentItem, torrentResult.exceptionOrNull()?.message ?: "Failed to check TorBox")
                return
            }

            if (torrent == null) {
                val queued = torBoxRepository.isQueued(torrentId, hash).getOrDefault(false)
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

                        val selectedFile = currentItem.torBoxFileId?.let { fileId ->
                            readiness.files.firstOrNull { it.id == fileId }
                        }
                        if (selectedFile != null) {
                            maybeDownloadTorBoxFile(currentItem, torrent.id, selectedFile, manual)
                        } else if (readiness.files.size == 1) {
                            maybeDownloadTorBoxFile(currentItem, torrent.id, readiness.files.first(), manual)
                        } else {
                            _uiState.value = _uiState.value.copy(
                                sourceAddingId = null,
                                pendingFiles = readiness.files,
                                pendingLibraryItemId = currentItem.id,
                                pendingTorrentId = torrent.id,
                                sourceActionMessage = "Choose a file to download",
                                sourceActionError = null,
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
        val stillQueued = torBoxRepository.isQueued(torrentId, hash).getOrDefault(false)
        if (stillQueued) {
            updateWaiting(
                currentItem,
                "Still in TorBox queue. Open TorBox queue or retry later.",
            )
        } else {
            markDownloadFailed(
                currentItem,
                "TorBox accepted the request, but it is not visible in your queue or downloads yet. Check TorBox, then retry.",
            )
        }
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
            try {
                resumeSavedDownload(item, manual)
            } finally {
                autoResumingItemIds.remove(item.id)
            }
        }
    }

    private suspend fun resumeSavedDownload(item: LibraryItemEntity, manual: Boolean) {
        val savedItem = item.id.takeIf { it > 0 }?.let { libraryRepository.getById(it) } ?: item
        if (!savedItem.shouldResumeDownload()) return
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
        )
    }

    private suspend fun updateWaiting(item: LibraryItemEntity, message: String): LibraryItemEntity {
        val waiting = item.copy(
            downloadStatus = DownloadStatus.WAITING,
            downloadError = null,
        )
        libraryRepository.update(waiting)
        markMatchingSource(waiting)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(waiting),
            sourceAddingId = waiting.sourceId,
            sourceActionMessage = message,
            sourceActionError = null,
        )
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
            MediaFormat.MP3 -> ".mp3"
            MediaFormat.M4B -> ".m4b"
            MediaFormat.OGG -> ".ogg"
            MediaFormat.AAC -> ".aac"
            MediaFormat.UNKNOWN -> ""
        }
        return if (extension.isNotBlank() && !title.endsWith(extension, ignoreCase = true)) {
            "$title$extension"
        } else {
            title
        }
    }

    private suspend fun downloadTorBoxFile(
        item: LibraryItemEntity,
        torrentId: Int,
        file: TorBoxDownloadableFile,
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
            torrentId = torrentId,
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

    private suspend fun maybeDownloadTorBoxFile(
        item: LibraryItemEntity,
        torrentId: Int,
        file: TorBoxDownloadableFile,
        manual: Boolean,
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
                sourceActionMessage = "Ready in TorBox. Connect to WiFi or tap Download.",
                sourceActionError = null,
            )
            return
        }

        downloadTorBoxFile(item, torrentId, file)
    }

    private suspend fun canAutoDownload(): Boolean {
        val settings = userSettingsDao.get()
        return settings?.autoDownload == true && downloadNetworkPolicy.isWifiConnected()
    }

    private suspend fun markDownloadFailed(item: LibraryItemEntity, message: String) {
        val failed = item.copy(
            downloadStatus = DownloadStatus.FAILED,
            downloadError = message,
        )
        libraryRepository.update(failed)
        markMatchingSource(failed)
        _uiState.value = _uiState.value.copy(
            item = _uiState.value.item?.mergeDownloadState(failed),
            sourceAddingId = null,
            downloadProgress = null,
            sourceActionError = message,
            sourceActionMessage = null,
        )
    }

    private suspend fun prepareLibraryItem(
        target: LibraryItemEntity,
        remote: String,
    ): LibraryItemEntity {
        val sourceId = stableSourceId(target, remote)
        val existing = libraryRepository.findBySource(ContentSource.CUSTOM_SCRAPER.name, sourceId)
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
        val identitySource = if (existing == null && savedMetadata != null) savedMetadata.source else ContentSource.CUSTOM_SCRAPER
        val identitySourceId = if (existing == null && savedMetadata != null) {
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
            torBoxTorrentId = download.torBoxTorrentId,
            torBoxFileId = download.torBoxFileId,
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
                                    downloadStatus = savedItem.downloadStatus,
                                    downloadError = savedItem.downloadError,
                                    localFilePath = savedItem.localFilePath,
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
            DownloadSourcePolicy.canStartTorBoxDownload(this)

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

    private fun sourceMatchScore(target: LibraryItemEntity, candidate: LibraryItemEntity): Int {
        val targetTitle = target.title.normalizedSearchText()
        val targetAuthor = target.author.normalizedSearchText()
        val candidateTitle = candidate.title.normalizedSearchText()
        val candidateAuthor = candidate.author.normalizedSearchText()
        var score = 0
        if (candidateTitle == targetTitle) score += 100
        if (candidateTitle.contains(targetTitle) || targetTitle.contains(candidateTitle)) score += 60
        targetTitle.split(" ").filter { it.length > 2 }.forEach { token ->
            if (candidateTitle.contains(token)) score += 8
        }
        if (candidateAuthor == targetAuthor) score += 40
        if (targetAuthor.isNotBlank() && candidateAuthor.contains(targetAuthor)) score += 25
        targetAuthor.split(" ").filter { it.length > 2 }.forEach { token ->
            if (candidateTitle.contains(token) || candidateAuthor.contains(token)) score += 6
        }
        if (candidateTitle.startsWith(targetTitle)) score += 40
        if (candidate.format.name == "M4B") score += 20
        if (candidate.title.contains("complete", ignoreCase = true)) score -= 15
        if (candidate.title.contains("collection", ignoreCase = true)) score -= 20
        if (candidate.author.equals("Unknown", ignoreCase = true)) score -= 20
        return score
    }

    private fun String.normalizedSearchText(): String =
        lowercase()
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
            .replace(Regex("""\s+"""), " ")

    private companion object {
        const val TORBOX_POLL_ATTEMPTS = 6
        const val TORBOX_POLL_DELAY_MS = 5_000L
        val resumableDownloadStatuses = setOf(
            DownloadStatus.QUEUED,
            DownloadStatus.WAITING,
            DownloadStatus.READY,
            DownloadStatus.DOWNLOADING,
        )
    }
}
