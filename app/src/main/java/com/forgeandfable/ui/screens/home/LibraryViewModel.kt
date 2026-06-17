package com.forgeandfable.ui.screens.home

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.localimport.ImportLocalFilesUseCase
import com.forgeandfable.data.localimport.LocalImportSummary
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.CollectionItemCrossRef
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.DebridAudioPart
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.DebridAudioProvider
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridDownloadableFile
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxRemoteItem
import com.forgeandfable.data.repository.TorBoxAudioPart
import com.forgeandfable.data.repository.TorBoxAudioParts
import com.forgeandfable.data.repository.TorBoxDownloadableFile
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.ui.screens.settings.DebridDownloadProviderSelection
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class LibraryUiState(
    val items: List<LibraryWithProgress> = emptyList(),
    val libraryEntries: List<LibraryDisplayEntry> = emptyList(),
    val inProgressItems: List<LibraryWithProgress> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val collectionItemRefs: List<CollectionItemCrossRef> = emptyList(),
    val collectionShelves: List<LibraryCollectionShelf> = emptyList(),
    val expandedCollectionId: Long? = null,
    val addToCollectionItemId: Long? = null,
    val collectionError: String? = null,
    val collectionMessage: String? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val libraryLoadError: String? = null,
    val nowPlayingItemId: Long? = null,
    val isPlaying: Boolean = false,
    val torBoxInboxItems: List<DebridInboxItem> = emptyList(),
    val torBoxInboxLoading: Boolean = false,
    val torBoxInboxEnabled: Boolean = false,
    val torBoxInboxError: String? = null,
    val torBoxAddedItemId: String? = null,
    val torBoxDownloadingId: String? = null,
    val torBoxDownloadProgress: Float? = null,
    val torBoxDownloadError: String? = null,
    val isImporting: Boolean = false,
    val importProgress: Float = 0f,
    val importSummary: LocalImportSummary? = null,
)

data class LibraryCollectionShelf(
    val collection: CollectionEntity,
    val items: List<LibraryWithProgress>,
)

enum class DebridInboxProvider {
    TORBOX,
    REAL_DEBRID,
}

data class DebridInboxItem(
    val provider: DebridInboxProvider,
    val id: String,
    val name: String,
    val displaySource: String,
    val size: Long?,
    val torBoxItem: TorBoxRemoteItem? = null,
    val realDebridItems: List<LibraryItemEntity> = emptyList(),
    val realDebridTorrentId: String? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
    private val userSettingsDao: UserSettingsDao,
    private val tokenProvider: TokenProvider,
    private val appStorageDownloader: AppStorageDownloader,
    private val importLocalFiles: ImportLocalFilesUseCase,
    val playerManager: ForgePlayerManager,
    private val snackbarController: SnackbarController,
    @ApplicationContext
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()
    init {
        viewModelScope.launch {
            libraryRepository.observeAll().collect { items ->
                val inProgress = items.filter { wp ->
                    wp.progress != null && !wp.progress.isCompleted
                }
                val updated = _uiState.value.copy(
                    items = items,
                    libraryEntries = LibrarySeriesMapper.libraryEntriesFor(items),
                    inProgressItems = inProgress,
                    isLoading = false,
                )
                _uiState.value = updated.withCollectionShelves()
            }
        }

        viewModelScope.launch {
            libraryRepository.observeAllCollections().collect { collections ->
                _uiState.value = _uiState.value.copy(
                    collections = collections,
                ).withCollectionShelves()
            }
        }

        viewModelScope.launch {
            libraryRepository.observeCollectionItemRefs().collect { refs ->
                _uiState.value = _uiState.value.copy(
                    collectionItemRefs = refs,
                ).withCollectionShelves()
            }
        }

        viewModelScope.launch {
            userSettingsDao.observe().collect {
                val hasDebridToken = !tokenProvider.getToken().isNullOrBlank() ||
                    !tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).isNullOrBlank()
                val current = _uiState.value
                _uiState.value = current.copy(
                    torBoxInboxEnabled = hasDebridToken,
                    torBoxInboxItems = if (hasDebridToken) current.torBoxInboxItems else emptyList(),
                    torBoxInboxError = if (hasDebridToken) current.torBoxInboxError else null,
                    torBoxInboxLoading = if (hasDebridToken) current.torBoxInboxLoading else false,
                )
                if (hasDebridToken) {
                    loadTorBoxInbox()
                }
            }
        }

        // Observe player state — start/stop periodic save when playing changes
        viewModelScope.launch {
            playerManager.playbackState.collect { state ->
                _uiState.value = _uiState.value.copy(isPlaying = state.isPlaying)
            }
        }
    }

    /** Handle item tap: open details so playback, sources, and download state are available. */
    fun onItemTap(
        item: LibraryItemEntity,
        onNavigateToBookDetail: (Long) -> Unit,
    ) {
        onNavigateToBookDetail(item.id)
    }

    /** Start playback immediately. */
    fun playItem(item: LibraryItemEntity) {
        val urls = playbackUrls(item)
        if (urls.isEmpty()) return

        viewModelScope.launch {
            val existingProgress = _uiState.value.items
                .find { wp -> wp.item.id == item.id }
                ?.progress
            val audibleChapters = audibleRepository.fetchChaptersForItem(item)

            playerManager.loadAndPlay(
                urls = urls,
                title = item.title,
                author = item.author,
                coverUrl = item.coverUrl,
                seekToMs = existingProgress?.positionMs ?: 0L,
                libraryItemId = item.id,
                chapterTitles = audibleChapters,
                partDurationsMs = TorBoxAudioParts.decodeLocalDurations(item.localPartDurationsMs),
            )
            _uiState.value = _uiState.value.copy(nowPlayingItemId = item.id)
        }

    }

    fun loadTorBoxInbox() {
        viewModelScope.launch {
            val torBoxToken = tokenProvider.getToken()
            val realDebridToken = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID)
            if (torBoxToken.isNullOrBlank() && realDebridToken.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(
                    torBoxInboxItems = emptyList(),
                    torBoxInboxLoading = false,
                    torBoxInboxError = "Add a debrid API key in Settings to show the inbox.",
                )
                return@launch
            }

            _uiState.value = _uiState.value.copy(
                torBoxInboxLoading = true,
                torBoxInboxError = null,
            )

            val inboxItems = mutableListOf<DebridInboxItem>()
            val errors = mutableListOf<String>()

            if (!torBoxToken.isNullOrBlank()) {
                torBoxRepository.fetchRemoteInboxItems(bypassCache = true).fold(
                    onSuccess = { remoteItems ->
                        inboxItems += torBoxRepository.filterBrowseableBookRemoteItems(remoteItems).map { it.toDebridInboxItem() }
                    },
                    onFailure = { error -> errors += torBoxFailureMessage(error) },
                )
            }

            if (!realDebridToken.isNullOrBlank()) {
                realDebridRepository.fetchTorrents().fold(
                    onSuccess = { torrents ->
                        inboxItems += torrents
                            .map { torrent -> torrent to realDebridRepository.mapRemoteTorrentToItems(torrent) }
                            .filter { (_, items) -> items.isNotEmpty() }
                            .map { (torrent, items) ->
                                DebridInboxItem(
                                    provider = DebridInboxProvider.REAL_DEBRID,
                                    id = "real-debrid:${torrent.id}",
                                    name = torrent.filename ?: items.firstOrNull()?.title ?: torrent.id,
                                    displaySource = "Real-Debrid",
                                    size = torrent.bytes,
                                    realDebridItems = items,
                                    realDebridTorrentId = torrent.id,
                                )
                            }
                    },
                    onFailure = { error -> errors += realDebridFailureMessage(error) },
                )
            }

            _uiState.value = _uiState.value.copy(
                torBoxInboxItems = inboxItems.sortedBy { it.name.lowercase() },
                torBoxInboxLoading = false,
                torBoxInboxError = when {
                    inboxItems.isNotEmpty() -> null
                    errors.isNotEmpty() -> errors.joinToString(" ")
                    else -> "No book or audiobook items found in your debrid inbox."
                },
            )
        }
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, libraryLoadError = null)
            runCatching {
                if (_uiState.value.torBoxInboxEnabled) loadTorBoxInbox()
                delay(400)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    libraryLoadError = error.message ?: "Library refresh failed",
                )
            }
            _uiState.value = _uiState.value.copy(isRefreshing = false)
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.isImporting) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isImporting = true,
                importProgress = 0f,
                importSummary = null,
            )
            val summary = runCatching {
                importLocalFiles(uris) { progress ->
                    _uiState.value = _uiState.value.copy(importProgress = progress)
                }
            }.getOrElse { error ->
                LocalImportSummary(
                    importedCount = 0,
                    duplicateCount = 0,
                    failures = listOf(error.message ?: "Import failed"),
                )
            }
            _uiState.value = _uiState.value.copy(
                isImporting = false,
                importProgress = 1f,
                importSummary = summary,
            )
        }
    }

    fun clearImportSummary() {
        _uiState.value = _uiState.value.copy(importSummary = null)
    }

    fun toggleCollectionExpanded(collectionId: Long) {
        _uiState.value = _uiState.value.copy(
            expandedCollectionId = if (_uiState.value.expandedCollectionId == collectionId) null else collectionId,
        )
    }

    fun showAddToCollection(itemId: Long) {
        _uiState.value = _uiState.value.copy(
            addToCollectionItemId = itemId,
            collectionError = null,
            collectionMessage = null,
        )
    }

    fun dismissAddToCollection() {
        _uiState.value = _uiState.value.copy(addToCollectionItemId = null)
    }

    fun createCollection(name: String) {
        viewModelScope.launch {
            runCatching {
                libraryRepository.createCollection(name)
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        collectionError = null,
                        collectionMessage = "Collection created",
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        collectionError = error.message ?: "Could not create collection",
                        collectionMessage = null,
                    )
                },
            )
        }
    }

    fun renameCollection(id: Long, name: String) {
        viewModelScope.launch {
            runCatching {
                libraryRepository.renameCollection(id, name)
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        collectionError = null,
                        collectionMessage = "Collection renamed",
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        collectionError = error.message ?: "Could not rename collection",
                        collectionMessage = null,
                    )
                },
            )
        }
    }

    fun deleteCollection(id: Long) {
        viewModelScope.launch {
            runCatching {
                libraryRepository.deleteCollection(id)
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        expandedCollectionId = _uiState.value.expandedCollectionId.takeUnless { it == id },
                        collectionError = null,
                        collectionMessage = "Collection deleted",
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        collectionError = error.message ?: "Could not delete collection",
                        collectionMessage = null,
                    )
                },
            )
        }
    }

    fun addItemToCollection(collectionId: Long, itemId: Long) {
        viewModelScope.launch {
            runCatching {
                libraryRepository.addItemToCollection(collectionId, itemId)
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        collectionError = null,
                        collectionMessage = "Added to collection",
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        collectionError = error.message ?: "Could not add to collection",
                        collectionMessage = null,
                    )
                },
            )
        }
    }

    fun removeItemFromCollection(collectionId: Long, itemId: Long) {
        viewModelScope.launch {
            runCatching {
                libraryRepository.removeItemFromCollection(collectionId, itemId)
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        collectionError = null,
                        collectionMessage = "Removed from collection",
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        collectionError = error.message ?: "Could not remove from collection",
                        collectionMessage = null,
                    )
                },
            )
        }
    }

    fun addTorrentToLibrary(inboxItem: DebridInboxItem) {
        viewModelScope.launch {
            val items = when (inboxItem.provider) {
                DebridInboxProvider.TORBOX -> inboxItem.torBoxItem?.let { torBoxRepository.mapRemoteItemToItems(it) }.orEmpty()
                DebridInboxProvider.REAL_DEBRID -> inboxItem.realDebridItems
            }
            var added = false
            items.forEach { item ->
                val existing = libraryRepository.findBySource(
                    item.source.name,
                    item.sourceId,
                )
                if (existing == null) {
                    val newId = libraryRepository.insert(item)
                    val savedItem = item.copy(id = newId)
                    val enrichedItem = enrichMetadataIfNeeded(savedItem)
                    downloadInboxItem(enrichedItem, inboxItem)
                    added = true
                }
            }
            if (added) {
                _uiState.value = _uiState.value.copy(
                    torBoxAddedItemId = inboxItem.id,
                )
                delay(2000)
                _uiState.value = _uiState.value.copy(torBoxAddedItemId = null)
            }
        }
    }

    private suspend fun downloadInboxItem(item: LibraryItemEntity, inboxItem: DebridInboxItem) {
        val settings = userSettingsDao.get()
        val (torBoxEnabled, realDebridEnabled) = DebridDownloadProviderSelection.normalize(
            torBoxEnabled = settings?.torBoxEnabled == true,
            realDebridEnabled = settings?.realDebridEnabled == true,
        )
        when (item.source) {
            ContentSource.REAL_DEBRID -> {
                if (realDebridEnabled) {
                    if (item.downloadStatus == DownloadStatus.WAITING || item.downloadStatus == DownloadStatus.QUEUED) {
                        markDebridWaiting(
                            item,
                            "Real-Debrid is preparing this download. This will continue automatically.",
                        )
                    } else {
                        downloadDirectRealDebridSource(item, inboxItem.realDebridTorrentId)
                    }
                } else {
                    markTorBoxDownloadFailed(
                        item,
                        "Added to library. Enable Real-Debrid in Settings to download this inbox item.",
                    )
                }
            }
            else -> {
                if (torBoxEnabled) {
                    if (item.downloadStatus == DownloadStatus.WAITING || item.downloadStatus == DownloadStatus.QUEUED) {
                        markDebridWaiting(
                            item,
                            "TorBox is preparing this download. This will continue automatically.",
                        )
                    } else {
                        downloadDirectTorBoxSource(item)
                    }
                } else {
                    markTorBoxDownloadFailed(
                        item,
                        "Added to library. Enable TorBox in Settings to download this inbox item.",
                    )
                }
            }
        }
    }

    private suspend fun downloadDirectRealDebridSource(item: LibraryItemEntity, torrentId: String?) {
        if (!DebridDownloadLocks.tryAcquire(item.id)) return
        try {
            downloadDirectRealDebridSourceLocked(item, torrentId)
        } finally {
            DebridDownloadLocks.release(item.id)
        }
    }

    private suspend fun downloadDirectRealDebridSourceLocked(item: LibraryItemEntity, torrentId: String?) {
        val token = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).orEmpty()
        if (token.isBlank()) {
            markTorBoxDownloadFailed(item, "Add your Real-Debrid API token in Settings before downloading.")
            return
        }

        val downloading = item.copy(
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        libraryRepository.update(downloading)
        _uiState.value = _uiState.value.copy(
            torBoxDownloadingId = "${downloading.id}",
            torBoxDownloadProgress = 0f,
            torBoxDownloadError = null,
        )

        val audioParts = DebridAudioParts.decode(downloading.torBoxAudioParts)
            .filter { it.provider == DebridAudioProvider.REAL_DEBRID }
        if (audioParts.size >= 2) {
            downloadGroupedRealDebridAudioParts(downloading, torrentId ?: downloading.realDebridTorrentId, audioParts)
            return
        }

        val resolvedUrl = if (!downloading.remoteUrl.isNullOrBlank() && torrentId == null) {
            realDebridRepository.unrestrict(downloading.remoteUrl).getOrElse { error ->
                markTorBoxDownloadFailed(downloading, error.message ?: "Failed to request Real-Debrid download URL")
                return
            }
        } else {
            val id = torrentId ?: downloading.realDebridTorrentId
            if (id.isNullOrBlank()) {
                markTorBoxDownloadFailed(downloading, "Real-Debrid did not provide a torrent ID.")
                return
            }
            realDebridRepository.resolveDownloadUrl(id, downloading.realDebridFileId).getOrElse { error ->
                markTorBoxDownloadFailed(downloading, error.message ?: "Failed to request Real-Debrid download URL")
                return
            }
        }

        val resolvedFile = resolvedUrl.file
        val downloadingWithMetadata = downloading.copy(
            fileSize = resolvedUrl.fileSize ?: resolvedFile?.size ?: downloading.fileSize,
            mediaType = resolvedFile?.mediaType ?: downloading.mediaType,
            format = resolvedFile?.format ?: downloading.format,
            realDebridFileId = resolvedFile?.id ?: downloading.realDebridFileId,
        )
        if (downloadingWithMetadata != downloading) {
            libraryRepository.update(downloadingWithMetadata)
        }

        appStorageDownloader.downloadToAppStorage(
            url = resolvedUrl.downloadUrl,
            fileNameHint = resolvedUrl.fileName ?: directRealDebridFileName(downloadingWithMetadata),
        ) { progress ->
            _uiState.value = _uiState.value.copy(
                torBoxDownloadingId = "${downloadingWithMetadata.id}",
                torBoxDownloadProgress = progress,
                torBoxDownloadError = null,
            )
        }.fold(
            onSuccess = { path ->
                val downloaded = downloadingWithMetadata.copy(
                    localFilePath = path,
                    remoteUrl = resolvedUrl.downloadUrl,
                    downloadStatus = DownloadStatus.DOWNLOADED,
                    downloadError = null,
                )
                libraryRepository.update(downloaded)
                _uiState.value = _uiState.value.copy(
                    torBoxDownloadingId = null,
                    torBoxDownloadProgress = null,
                    torBoxDownloadError = null,
                )
            },
            onFailure = { error ->
                markTorBoxDownloadFailed(downloadingWithMetadata, error.message ?: "Failed to download file")
            },
        )
    }

    private suspend fun enrichMetadataIfNeeded(item: LibraryItemEntity): LibraryItemEntity {
        val needsCover = item.coverUrl.isNullOrBlank()
        val needsDescription = item.description.isBlank()
        if (!needsCover && !needsDescription) return item

        val audibleMatch = audibleRepository.search(item.title, item.author, "us")
            .getOrNull()
            ?.firstOrNull()
            ?: return item

        val enriched = item.copy(
            coverUrl = if (needsCover) audibleMatch.coverUrl else item.coverUrl,
            description = if (needsDescription) audibleMatch.description else item.description,
        )
        libraryRepository.update(enriched)
        return enriched
    }

    private suspend fun downloadDirectTorBoxSource(item: LibraryItemEntity) {
        if (!DebridDownloadLocks.tryAcquire(item.id)) return
        try {
            downloadDirectTorBoxSourceLocked(item)
        } finally {
            DebridDownloadLocks.release(item.id)
        }
    }

    private suspend fun downloadDirectTorBoxSourceLocked(item: LibraryItemEntity) {
        val token = tokenProvider.getToken().orEmpty()
        if (token.isBlank()) {
            markTorBoxDownloadFailed(item, "Add your TorBox API key in Settings before downloading.")
            return
        }

        val audioParts = TorBoxAudioParts.decode(item.torBoxAudioParts)
        if (audioParts.size >= 2) {
            downloadGroupedTorBoxAudioParts(item, audioParts, token)
            return
        }

        val sourceType = TorBoxSourceType.fromSourceId(item.sourceId)
        val resolvedUrl = torBoxRepository.resolveDownloadUrl(
            token = token,
            sourceType = sourceType,
            itemId = item.torBoxTorrentId,
            fileId = item.torBoxFileId,
            remoteUrl = item.remoteUrl,
        ).getOrElse { error ->
            markTorBoxDownloadFailed(item, error.message ?: "Failed to request TorBox download URL")
            return
        }

        val downloading = item.copy(
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        libraryRepository.update(downloading)
        _uiState.value = _uiState.value.copy(
            torBoxDownloadingId = "${downloading.id}",
            torBoxDownloadProgress = 0f,
            torBoxDownloadError = null,
        )

        appStorageDownloader.downloadToAppStorage(
            url = resolvedUrl.url,
            fileNameHint = directTorBoxFileName(downloading),
            bearerToken = token,
        ) { progress ->
            _uiState.value = _uiState.value.copy(
                torBoxDownloadingId = "${downloading.id}",
                torBoxDownloadProgress = progress,
                torBoxDownloadError = null,
            )
        }.fold(
            onSuccess = { path ->
                val downloaded = downloading.copy(
                    localFilePath = path,
                    remoteUrl = resolvedUrl.url,
                    downloadStatus = DownloadStatus.DOWNLOADED,
                    downloadError = null,
                )
                libraryRepository.update(downloaded)
                _uiState.value = _uiState.value.copy(
                    torBoxDownloadingId = null,
                    torBoxDownloadProgress = null,
                    torBoxDownloadError = null,
                )
            },
            onFailure = { error ->
                val message = torBoxDownloadFailureMessage(resolvedUrl.requestError, error)
                markTorBoxDownloadFailed(
                    downloading,
                    message,
                )
            },
        )
    }

    private suspend fun downloadGroupedTorBoxAudioParts(
        item: LibraryItemEntity,
        parts: List<TorBoxAudioPart>,
        token: String,
    ) {
        val downloading = item.copy(
            downloadStatus = DownloadStatus.DOWNLOADING,
            downloadError = null,
        )
        libraryRepository.update(downloading)
        _uiState.value = _uiState.value.copy(
            torBoxDownloadingId = "${downloading.id}",
            torBoxDownloadProgress = 0f,
            torBoxDownloadError = null,
        )

        val sourceType = TorBoxSourceType.fromSourceId(item.sourceId)
        val downloadedParts = mutableListOf<TorBoxAudioPart>()
        parts.forEachIndexed { index, part ->
            val resolvedUrl = torBoxRepository.resolveDownloadUrl(
                token = token,
                sourceType = sourceType,
                itemId = item.torBoxTorrentId,
                fileId = part.id,
                remoteUrl = part.downloadUrl,
            ).getOrElse { error ->
                markTorBoxDownloadFailed(downloading, error.message ?: "Failed to request TorBox download URL")
                return
            }

            appStorageDownloader.downloadToAppStorage(
                url = resolvedUrl.url,
                fileNameHint = groupedPartFileName(downloading, index, part),
                bearerToken = token,
            ) { progress ->
                val overall = ((index + progress) / parts.size).coerceIn(0f, 1f)
                _uiState.value = _uiState.value.copy(
                    torBoxDownloadingId = "${downloading.id}",
                    torBoxDownloadProgress = overall,
                    torBoxDownloadError = null,
                )
            }.fold(
                onSuccess = { path ->
                    downloadedParts += part.copy(downloadUrl = resolvedUrl.url, localPath = path)
                },
                onFailure = { error ->
                    markTorBoxDownloadFailed(downloading, torBoxDownloadFailureMessage(resolvedUrl.requestError, error))
                    return
                },
            )
        }

        val paths = downloadedParts.mapNotNull { it.localPath }
        val downloaded = downloading.copy(
            localFilePath = paths.firstOrNull(),
            localPartPaths = TorBoxAudioParts.encodeLocalPaths(paths),
            torBoxAudioParts = TorBoxAudioParts.encode(downloadedParts),
            downloadStatus = DownloadStatus.DOWNLOADED,
            downloadError = null,
        )
        libraryRepository.update(downloaded)
        _uiState.value = _uiState.value.copy(
            torBoxDownloadingId = null,
            torBoxDownloadProgress = null,
            torBoxDownloadError = null,
        )
    }

    private suspend fun downloadGroupedRealDebridAudioParts(
        item: LibraryItemEntity,
        torrentId: String?,
        parts: List<DebridAudioPart>,
    ) {
        val id = torrentId ?: item.realDebridTorrentId
        if (id.isNullOrBlank()) {
            markTorBoxDownloadFailed(item, "Real-Debrid did not provide a torrent ID.")
            return
        }
        val files = parts.map { part ->
            RealDebridDownloadableFile(
                id = part.id,
                name = part.displayName,
                path = part.path,
                size = part.size,
                mediaType = MediaType.AUDIOBOOK,
                format = part.format,
                linkIndex = null,
            )
        }
        val resolutions = realDebridRepository.resolveGroupedAudioDownloadUrls(id, files).getOrElse { error ->
            markTorBoxDownloadFailed(item, error.message ?: "Failed to request Real-Debrid download URLs")
            return
        }

        val downloadedParts = mutableListOf<DebridAudioPart>()
        resolutions.forEachIndexed { index, resolution ->
            val file = resolution.file
            val part = parts.firstOrNull { it.id == file?.id } ?: parts[index]
            appStorageDownloader.downloadToAppStorage(
                url = resolution.downloadUrl,
                fileNameHint = resolution.fileName ?: groupedPartFileName(item, index, part),
            ) { progress ->
                val overall = ((index + progress) / resolutions.size).coerceIn(0f, 1f)
                _uiState.value = _uiState.value.copy(
                    torBoxDownloadingId = "${item.id}",
                    torBoxDownloadProgress = overall,
                    torBoxDownloadError = null,
                )
            }.fold(
                onSuccess = { path ->
                    downloadedParts += part.copy(
                        downloadUrl = resolution.downloadUrl,
                        localPath = path,
                        size = resolution.fileSize ?: part.size,
                    )
                },
                onFailure = { error ->
                    markTorBoxDownloadFailed(item, error.message ?: "Failed to download file")
                    return
                },
            )
        }

        val paths = downloadedParts.mapNotNull { it.localPath }
        val downloaded = item.copy(
            localFilePath = paths.firstOrNull(),
            localPartPaths = DebridAudioParts.encodeLocalPaths(paths),
            torBoxAudioParts = DebridAudioParts.encode(downloadedParts),
            downloadStatus = DownloadStatus.DOWNLOADED,
            downloadError = null,
        )
        libraryRepository.update(downloaded)
        _uiState.value = _uiState.value.copy(
            torBoxDownloadingId = null,
            torBoxDownloadProgress = null,
            torBoxDownloadError = null,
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

    private suspend fun markTorBoxDownloadFailed(item: LibraryItemEntity, message: String) {
        val failed = item.copy(
            downloadStatus = DownloadStatus.FAILED,
            downloadError = message,
        )
        libraryRepository.update(failed)
        _uiState.value = _uiState.value.copy(
            torBoxDownloadingId = null,
            torBoxDownloadProgress = null,
            torBoxDownloadError = message,
        )
    }

    private suspend fun markDebridWaiting(item: LibraryItemEntity, message: String) {
        val waiting = item.copy(
            downloadStatus = DownloadStatus.WAITING,
            downloadError = message,
        )
        libraryRepository.update(waiting)
        _uiState.value = _uiState.value.copy(
            torBoxDownloadingId = null,
            torBoxDownloadProgress = null,
            torBoxDownloadError = null,
        )
        val settings = userSettingsDao.get()
        DebridDownloadRetryWorker.enqueue(
            context = appContext,
            allowMobileDataDownloads = settings?.allowMobileDataDownloads == true,
        )
    }

    private fun directTorBoxFileName(item: LibraryItemEntity): String {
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
            MediaFormat.UNKNOWN -> ""
        }
        return if (extension.isNotBlank() && !title.endsWith(extension, ignoreCase = true)) {
            "$title$extension"
        } else {
            title
        }
    }

    private fun directRealDebridFileName(item: LibraryItemEntity): String =
        directTorBoxFileName(item)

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
            .ifEmpty { listOfNotNull(item.localFilePath ?: item.remoteUrl).filter { it.isNotBlank() } }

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
        _uiState.value = _uiState.value.copy(nowPlayingItemId = null)
    }

    fun removeItem(item: LibraryItemEntity) {
        viewModelScope.launch {
            if (_uiState.value.nowPlayingItemId == item.id) {
                playerManager.pause()
                _uiState.value = _uiState.value.copy(nowPlayingItemId = null)
            }
            libraryRepository.delete(item.id)
            snackbarController.show("Removed from library")
        }
    }

    private fun torBoxFailureMessage(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("401") || message.contains("403", ignoreCase = true) ->
                "The debrid provider rejected the API key. Check it in Settings."
            message.isBlank() -> "Debrid request failed. Check your connection and try again."
            else -> "Debrid request failed: $message"
        }
    }

    private fun realDebridFailureMessage(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("401") || message.contains("403", ignoreCase = true) ->
                "Real-Debrid rejected the API token. Check it in Settings."
            message.isBlank() -> "Real-Debrid request failed. Check your connection and try again."
            else -> "Real-Debrid request failed: $message"
        }
    }
}

private fun LibraryUiState.withCollectionShelves(): LibraryUiState {
    return copy(
        collectionShelves = LibraryCollectionsMapper.shelvesFor(
            collections = collections,
            refs = collectionItemRefs,
            items = items,
        ),
    )
}

private fun TorBoxRemoteItem.toDebridInboxItem(): DebridInboxItem =
    DebridInboxItem(
        provider = DebridInboxProvider.TORBOX,
        id = sourceType.sourceId(id),
        name = name,
        displaySource = displaySource,
        size = size,
        torBoxItem = this,
    )
