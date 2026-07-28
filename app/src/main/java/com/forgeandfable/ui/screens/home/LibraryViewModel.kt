package com.forgeandfable.ui.screens.home

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.data.download.ManagedDownloadCleanup
import com.forgeandfable.data.download.MultipartDownloadResumePolicy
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
import com.forgeandfable.domain.model.LibrarySelectionState
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.model.clearSelections
import com.forgeandfable.domain.model.exit
import com.forgeandfable.domain.model.selectAll
import com.forgeandfable.domain.model.selectedCount
import com.forgeandfable.domain.model.toggleBook
import com.forgeandfable.domain.model.toggleSeries
import com.forgeandfable.domain.export.BulkExportApi
import com.forgeandfable.domain.export.BulkExportResponse
import com.forgeandfable.domain.export.KindleExportRequestBuilder
import com.forgeandfable.domain.export.KindleExportStatus
import com.forgeandfable.domain.export.KindleExportWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.ui.screens.settings.DebridDownloadProviderSelection
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import javax.inject.Inject

data class LibraryUiState(
    val allItems: List<LibraryWithProgress> = emptyList(),
    val items: List<LibraryWithProgress> = emptyList(),
    val libraryEntries: List<LibraryDisplayEntry> = emptyList(),
    val inProgressItems: List<LibraryWithProgress> = emptyList(),
    val selectedCategory: MediaType? = null,
    val finishedFilter: LibraryFinishedFilter = LibraryFinishedFilter.ALL,
    val librarySearchQuery: String = "",
    val collections: List<CollectionEntity> = emptyList(),
    val collectionItemRefs: List<CollectionItemCrossRef> = emptyList(),
    val collectionShelves: List<LibraryCollectionShelf> = emptyList(),
    val expandedCollectionId: Long? = null,
    val addToCollectionItemId: Long? = null,
    /**
     * When non-null, the AddToCollectionSheet should apply its chosen
     * collection to every book id in this set (instead of just the
     * primary item). Populated only by the bulk toolbar flow; null when
     * the sheet is showing for a single-item context menu.
     */
    val addToCollectionSelectionIds: Set<Long> = emptySet(),
    /**
     * Bulk-delete state. When non-null, the confirm-delete dialog shows
     * "this and N others" copy and the confirm action iterates the set.
     */
    val pendingBulkDelete: Set<Long>? = null,
    val pendingBulkDeletePrimary: LibraryItemEntity? = null,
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
    val selectionState: LibrarySelectionState = LibrarySelectionState(),
    val showKindleExportSheet: Boolean = false,
    val kindleEmail: String = "",
    val kindleExportStatus: KindleExportStatus? = null,
    /**
     * Bulk device-export state. When non-null, the SAF OpenDocumentTree
     * folder picker is about to be launched. Cleared after the picker
     * returns (success or cancel).
     */
    val pendingDeviceExport: Set<Long>? = null,
    /**
     * Audit fix B9: monotonic trigger for the SAF-picker LaunchedEffect.
     * The effect keys off this counter (not the Set itself) so that:
     *  - Re-composition during rotation does NOT re-fire the picker.
     *  - Tapping "Save to device" a second time (with the same selection)
     *    DOES re-fire the picker, because the counter increments.
     */
    val pendingDeviceExportTrigger: Int = 0,
    /** Inbox filter: media type (null = show all). */
    val inboxMediaTypeFilter: MediaType? = null,
    /** Inbox filter: text search query. */
    val inboxSearchQuery: String = "",
) {
    /** Inbox items filtered by media type + search query. */
    val filteredInboxItems: List<DebridInboxItem> by lazy {
        torBoxInboxItems.filter { item ->
            val matchesType = inboxMediaTypeFilter == null
                || item.inferredMediaType == null  // unknown type → always show
                || item.inferredMediaType == inboxMediaTypeFilter
            val matchesSearch = inboxSearchQuery.isBlank() || item.name.contains(inboxSearchQuery, ignoreCase = true)
            matchesType && matchesSearch
        }
    }
}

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
) {
    /** Infer media type from files, name keywords, or file extensions. */
    val inferredMediaType: MediaType? by lazy {
        // Best source: actual file list from TorBox detail endpoint
        val files = torBoxItem?.item?.files
        if (!files.isNullOrEmpty()) {
            val hasAudio = files.any { f ->
                val fn = f.name.lowercase()
                val mt = f.mimeType?.lowercase()
                mt?.startsWith("audio/") == true
                    || listOf(".m4b", ".m4a", ".mp3", ".flac", ".ogg", ".opus", ".aac", ".wma").any { it in fn }
            }
            val hasEbook = files.any { f ->
                val fn = f.name.lowercase()
                val mt = f.mimeType?.lowercase()
                mt?.startsWith("application/epub") == true
                    || mt == "application/pdf"
                    || mt?.startsWith("application/x-mobipocket") == true
                    || listOf(".epub", ".mobi", ".azw3", ".azw", ".pdf", ".fb2", ".cbz", ".cbr").any { it in fn }
            }
            when {
                hasAudio && !hasEbook -> MediaType.AUDIOBOOK
                hasEbook && !hasAudio -> MediaType.EBOOK
                hasAudio -> MediaType.AUDIOBOOK  // mixed → prefer audio label
                else -> null
            }
        } else {
            // Real-Debrid items already have mediaType set on their LibraryItemEntities
            if (realDebridItems.isNotEmpty()) {
                realDebridItems.firstOrNull()?.mediaType
            } else {
                val lower = name.lowercase()
                // Extension check (covers filenames in torrent name)
                val audioExts = listOf(".m4b", ".m4a", ".mp3", ".flac", ".ogg", ".opus", ".aac", ".wma")
                val ebookExts = listOf(".epub", ".mobi", ".azw3", ".azw", ".pdf", ".fb2", ".txt", ".cbz", ".cbr")
                when {
                    audioExts.any { it in lower } -> MediaType.AUDIOBOOK
                    ebookExts.any { it in lower } -> MediaType.EBOOK
                    // Keyword heuristics for torrent names without extensions
                    listOf("audiobook", "audio book", "narrated", "narrator", "read by").any { it in lower } -> MediaType.AUDIOBOOK
                    listOf("ebook", "e-book", "e book", "kindle", "digital edition").any { it in lower } -> MediaType.EBOOK
                    else -> null
                }
            }
        }
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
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
    private val bulkExportApi: BulkExportApi,
    val playerManager: ForgePlayerManager,
    private val snackbarController: SnackbarController,
    @ApplicationContext
    private val appContext: Context,
) : ViewModel() {
    private val filterPreferences = LibraryFilterPreferences.from(appContext)

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()
    private val _searchQuery = MutableStateFlow("")
    init {
        _uiState.value = _uiState.value.copy(finishedFilter = filterPreferences.read())
        viewModelScope.launch {
            _searchQuery
                .debounce { query -> if (query.isEmpty()) 0L else 300L }
                .flatMapLatest { query ->
                    val trimmed = query.trim()
                    if (trimmed.length >= 2) {
                        libraryRepository.searchWithProgress(trimmed)
                    } else {
                        libraryRepository.observeAll()
                    }
                }
                .collect { allItems ->
                    _uiState.value = _uiState.value.applyFilters(allItems)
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
            userSettingsDao.observe().collect { settings ->
                val hasDebridToken = !tokenProvider.getToken().isNullOrBlank() ||
                    !tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).isNullOrBlank()
                val current = _uiState.value
                _uiState.value = current.copy(
                    kindleEmail = settings?.kindleEmail ?: "",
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

    /**
     * Bulk-add entry point from the selection toolbar. Picks the first
     * selected book to drive the existing single-item AddToCollectionSheet,
     * and stashes the book IDs in `addToCollectionSelectionIds` so the
     * sheet's `onAdd` callback applies the chosen collection to ALL
     * selected books.
     *
     * Audit fix B12: previously the set was padded with negative-hashCode
     * long values derived from series names. That fed phantom IDs into
     * `libraryRepository.addItemToCollection` which then wrote
     * cross-ref rows pointing at non-existent books. The series names
     * are still tracked in `selectionState.selectedSeriesNames` for the
     * grid filter (LibraryScreen.kt:677), and they need not be encoded
     * into the book-ID set at all.
     */
    fun showAddToCollectionForSelection() {
        val selection = _uiState.value.selectionState
        if (!selection.isActive || !selection.hasSelection) return
        val firstBookId = selection.selectedItemIds.firstOrNull() ?: return
        _uiState.value = _uiState.value.copy(
            addToCollectionItemId = firstBookId,
            // Audit fix B12: only real book IDs go in here. Series names
            // are tracked separately in selectionState.
            addToCollectionSelectionIds = selection.selectedItemIds,
            collectionError = null,
            collectionMessage = null,
        )
    }

    /**
     * Bulk-remove entry point. Sets `pendingBulkDelete` so the
     * ConfirmDeleteDialog can show "this and N others" copy and the
     * confirm action iterates the full selection.
     */
    fun requestRemoveForSelection() {
        val selection = _uiState.value.selectionState
        if (!selection.isActive || !selection.hasSelection) return
        val firstBookId = selection.selectedItemIds.firstOrNull() ?: return
        val firstBook = _uiState.value.items
            .firstOrNull { it.item.id == firstBookId }
            ?.item ?: return
        _uiState.value = _uiState.value.copy(
            pendingBulkDelete = selection.selectedItemIds.toSet(),
            pendingBulkDeletePrimary = firstBook,
        )
    }

    fun dismissBulkDelete() {
        _uiState.value = _uiState.value.copy(
            pendingBulkDelete = null,
            pendingBulkDeletePrimary = null,
        )
    }

    /**
     * Bulk device-export entry point. Sets `pendingDeviceExport` to the
     * current selection so the LibraryScreen can react by launching the
     * SAF OpenDocumentTree folder picker. Also bumps the trigger counter
     * so repeated taps with the same selection re-fire the picker.
     */
    fun requestExportForSelection() {
        val selection = _uiState.value.selectionState
        if (!selection.isActive || !selection.hasSelection) return
        val current = _uiState.value
        _uiState.value = current.copy(
            pendingDeviceExport = selection.selectedItemIds.toSet(),
            pendingDeviceExportTrigger = current.pendingDeviceExportTrigger + 1,
        )
    }

    /**
     * Cancel a pending device-export (e.g. user backed out of the SAF
     * picker).
     */
    fun dismissDeviceExport() {
        _uiState.value = _uiState.value.copy(pendingDeviceExport = null)
    }

    /**
     * Bulk device-export worker. Copies each selected item's local file
     * (LibraryItemEntity.localFilePath) to the user-chosen destination
     * tree, using the item's title and format extension as the filename.
     *
     * @param treeUri SAF folder URI returned by ACTION_OPEN_DOCUMENT_TREE.
     */
    fun exportSelectedToTreeUri(treeUri: Uri) {
        val ids = _uiState.value.pendingDeviceExport ?: run {
            return
        }
        if (ids.isEmpty()) {
            _uiState.value = _uiState.value.copy(pendingDeviceExport = null)
            return
        }
        // UI UX Batch 10 + Audit: persistable URI permission. Without this
        // call, some SAF providers (notably Files) refuse subsequent writes
        // after the picker Activity is dismissed. Required on API 19+.
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                treeUri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val items = _uiState.value.items.filter { it.item.id in ids }
        viewModelScope.launch {
            val resolver = appContext.contentResolver
            var success = 0
            var failed = 0
            var firstError: String? = null
            for (entry in items) {
                val item = entry.item
                val localPath = item.localFilePath
                if (localPath.isNullOrBlank() || !File(localPath).exists()) {
                    failed++
                    firstError = firstError ?: "'${item.title}' isn't downloaded"
                    continue
                }
                // Audit fix B11: UNKNOWN format previously saved as "Title.unknown" — a
                // fake extension that confuses other apps. Now we omit the
                // extension entirely for UNKNOWN, falling back to a generic
                // "file" name. Title is sanitized in the same pass.
                // Audit fix L1: previously replaced only filesystem-illegal chars
                // (\\ / : * ? " < > |). Book titles with literal ".."
                // sequences passed through unchanged. SAF can't actually
                // traverse upward via createDocument, but the cosmetic
                // result is filenames that look like directory navigation.
                // Collapse runs of dots and strip control chars.
                val safeTitle = item.title
                    .replace(Regex("\\.+"), ".")
                    .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
                    .replace(Regex("^\\.+"), "")
                    .trim()
                    .ifBlank { "untitled" }
                val fileName = when (item.format) {
                    MediaFormat.UNKNOWN -> safeTitle
                    else -> "$safeTitle.${item.format.name.lowercase()}"
                }
                val target = runCatching {
                    DocumentsContract.createDocument(
                        resolver, treeUri, "application/octet-stream", fileName,
                    )
                }.getOrNull()
                if (target == null) {
                    failed++
                    firstError = firstError ?: "Could not create '$fileName' in chosen folder"
                    continue
                }
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        resolver.openOutputStream(target)?.use { out ->
                            FileInputStream(localPath).use { input ->
                                input.copyTo(out, bufferSize = 64 * 1024)
                            }
                        } ?: error("Could not open output stream")
                    }
                }
                if (result.isSuccess) success++
                else {
                    failed++
                    firstError = firstError
                        ?: "'${item.title}': ${result.exceptionOrNull()?.message ?: "write failed"}"
                }
            }
            _uiState.value = _uiState.value.copy(
                pendingDeviceExport = null,
                selectionState = _uiState.value.selectionState.exit(),
            )
            val msg = when {
                failed == 0 -> "Saved $success file(s) to chosen folder"
                success == 0 && firstError != null -> firstError
                success == 0 -> "Could not save $failed file(s)"
                else -> "Saved $success file(s); $failed failed"
            }
            snackbarController.show(msg)
        }
    }

    /** Switch library category tab (Ebook / Audio / All). */
    fun selectCategory(category: MediaType?) {
        _uiState.value = _uiState.value.copy(
            selectedCategory = category,
            selectionState = _uiState.value.selectionState.exit(),
        ).applyFilters(_uiState.value.allItems)
    }

    fun onLibrarySearchQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(librarySearchQuery = query)
        _searchQuery.value = query
    }

    fun clearLibrarySearch() {
        _uiState.value = _uiState.value.copy(librarySearchQuery = "")
        _searchQuery.value = ""
    }

    fun setFinishedFilter(filter: LibraryFinishedFilter) {
        filterPreferences.write(filter)
        _uiState.value = _uiState.value.copy(finishedFilter = filter)
            .applyFilters(_uiState.value.allItems)
    }

    /** Switch inbox media type filter (null = show all). */
    fun setInboxMediaTypeFilter(type: MediaType?) {
        _uiState.value = _uiState.value.copy(inboxMediaTypeFilter = type)
    }

    /** Update inbox text search query. */
    fun setInboxSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(inboxSearchQuery = query)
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
                        collectionError = friendlyCollectionError(error),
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
                        collectionError = friendlyCollectionError(error),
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
                        collectionError = friendlyCollectionError(error),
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
                        collectionError = friendlyCollectionError(error),
                        collectionMessage = null,
                    )
                },
            )
        }
    }

    /**
     * Bulk add: apply the chosen collection to every book id in
     * `itemIds`. Used by the selection-toolbar "Add to collection"
     * action — the AddToCollectionSheet hands back the chosen collection
     * and this method handles the iteration + clear-selection on success.
     */
    fun addItemsToCollection(collectionId: Long, itemIds: Set<Long>) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                itemIds.forEach { libraryRepository.addItemToCollection(collectionId, it) }
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        collectionError = null,
                        collectionMessage = if (itemIds.size == 1) "Added to collection" else "Added ${itemIds.size} books to collection",
                        addToCollectionItemId = null,
                        addToCollectionSelectionIds = emptySet(),
                        selectionState = _uiState.value.selectionState.exit(),
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        collectionError = friendlyCollectionError(error),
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
                        collectionError = friendlyCollectionError(error),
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
        val downloadedParts = MultipartDownloadResumePolicy.reconcile(
            remoteParts = parts,
            savedParts = TorBoxAudioParts.decode(downloading.torBoxAudioParts),
            downloadsDirectory = appStorageDownloader.managedDownloadsDirectory,
        ).parts.toMutableList()
        parts.forEachIndexed { index, part ->
                if (MultipartDownloadResumePolicy.isValidManagedFile(downloadedParts[index].localPath, appStorageDownloader.managedDownloadsDirectory)) {
                    _uiState.value = _uiState.value.copy(torBoxDownloadProgress = ((index + 1f) / parts.size).coerceIn(0f, 1f))
                    return@forEachIndexed
                }
                val resolvedUrl = torBoxRepository.resolveDownloadUrl(
                    token = token,
                    sourceType = sourceType,
                    itemId = item.torBoxTorrentId,
                    fileId = part.id,
                    remoteUrl = part.downloadUrl,
                ).getOrElse { error ->
                    val partial = downloading.copy(torBoxAudioParts = TorBoxAudioParts.encode(downloadedParts))
                    libraryRepository.update(partial)
                    markTorBoxDownloadFailed(partial, error.message ?: "Failed to request TorBox download URL")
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
                        downloadedParts[index] = part.copy(downloadUrl = resolvedUrl.url, localPath = path)
                        libraryRepository.update(downloading.copy(torBoxAudioParts = TorBoxAudioParts.encode(downloadedParts)))
                    },
                    onFailure = { error ->
                        markTorBoxDownloadFailed(
                            downloading.copy(torBoxAudioParts = TorBoxAudioParts.encode(downloadedParts)),
                            torBoxDownloadFailureMessage(resolvedUrl.requestError, error),
                        )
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
        val downloadedParts = MultipartDownloadResumePolicy.reconcile(
            remoteParts = parts,
            savedParts = DebridAudioParts.decode(item.torBoxAudioParts),
            downloadsDirectory = appStorageDownloader.managedDownloadsDirectory,
        ).parts.toMutableList()
        downloadedParts.forEachIndexed { index, part ->
                if (MultipartDownloadResumePolicy.isValidManagedFile(part.localPath, appStorageDownloader.managedDownloadsDirectory)) {
                    _uiState.value = _uiState.value.copy(torBoxDownloadProgress = ((index + 1f) / downloadedParts.size).coerceIn(0f, 1f))
                    return@forEachIndexed
                }
                val file = files.firstOrNull { it.id == part.id } ?: files[index]
                val resolution = realDebridRepository.resolveGroupedAudioDownloadUrl(id, file).getOrElse { error ->
                    markTorBoxDownloadFailed(
                        item.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)),
                        error.message ?: "Failed to request Real-Debrid download URL",
                    )
                    return
                }
                appStorageDownloader.downloadToAppStorage(
                    url = resolution.downloadUrl,
                    fileNameHint = resolution.fileName ?: groupedPartFileName(item, index, part),
                ) { progress ->
                    val overall = ((index + progress) / downloadedParts.size).coerceIn(0f, 1f)
                    _uiState.value = _uiState.value.copy(
                        torBoxDownloadingId = "${item.id}",
                        torBoxDownloadProgress = overall,
                        torBoxDownloadError = null,
                    )
                }.fold(
                    onSuccess = { path ->
                        downloadedParts[index] = part.copy(
                            downloadUrl = resolution.downloadUrl,
                            localPath = path,
                            size = resolution.fileSize ?: part.size,
                        )
                        libraryRepository.update(item.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)))
                    },
                    onFailure = { error ->
                        markTorBoxDownloadFailed(
                            item.copy(torBoxAudioParts = DebridAudioParts.encode(downloadedParts)),
                            error.message ?: "Failed to download file",
                        )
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

    private suspend fun markTorBoxDownloadFailed(item: LibraryItemEntity, message: String) {
        val failed = item.copy(
            downloadStatus = DownloadStatus.FAILED,
            downloadError = message,
        )
        libraryRepository.update(failed)
        val autoRetry = DownloadAttemptPolicy.isTransientDownloadError(IllegalStateException(message)) &&
            DownloadAttemptPolicy.isRetryEligible(failed)
        if (autoRetry) {
            val settings = userSettingsDao.get()
            DebridDownloadRetryWorker.enqueue(
                context = appContext,
                allowMobileDataDownloads = settings?.allowMobileDataDownloads == true,
            )
        }
        _uiState.value = _uiState.value.copy(
            torBoxDownloadingId = null,
            torBoxDownloadProgress = null,
            torBoxDownloadError = if (autoRetry) null else message,
            collectionMessage = if (autoRetry) "Download interrupted—retrying automatically…" else _uiState.value.collectionMessage,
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
            ManagedDownloadCleanup.deleteFilesForItem(
                item = item,
                downloadsDirectory = File(appContext.filesDir, "downloads"),
            )
            libraryRepository.delete(item.id)
            snackbarController.show("Removed from library")
        }
    }

    /**
     * Bulk remove: iterate every book id in `itemIds` and delete it.
     * Called by the confirm-delete dialog when invoked from the
     * selection-toolbar "Remove from library" action.
     */
    fun removeItems(itemIds: Set<Long>) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            val current = _uiState.value
            // Pause playback if any of the removed items is the now-playing one.
            val playingId = current.nowPlayingItemId
            if (playingId != null && playingId in itemIds) {
                playerManager.pause()
            }
            val managedDownloads = File(appContext.filesDir, "downloads")
            itemIds.forEach { itemId ->
                libraryRepository.getById(itemId)?.let { item ->
                    ManagedDownloadCleanup.deleteFilesForItem(item, managedDownloads)
                }
                libraryRepository.delete(itemId)
            }
            _uiState.value = _uiState.value.copy(
                nowPlayingItemId = if (playingId != null && playingId in itemIds) null else playingId,
                pendingBulkDelete = null,
                pendingBulkDeletePrimary = null,
                selectionState = _uiState.value.selectionState.exit(),
            )
            snackbarController.show(
                if (itemIds.size == 1) "Removed from library"
                else "Removed ${itemIds.size} books from library"
            )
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

    /**
     * Audit fix B13: collection / library-mutation repository methods
     * throw `IllegalArgumentException` with developer-facing messages
     * like "Collection not found" or "Default collections cannot be
     * renamed". These previously leaked straight into snackbars /
     * error states. This helper maps the known set of domain exceptions
     * to user-facing copy; unknown exceptions fall back to a generic
     * message so we never expose stack traces or class names.
     */
    private fun friendlyCollectionError(error: Throwable): String = when {
        error is IllegalArgumentException -> when {
            error.message?.contains("not found", ignoreCase = true) == true ->
                "That item no longer exists."
            error.message?.contains("Default", ignoreCase = true) == true ->
                "Built-in collections can't be changed."
            error.message?.contains("already", ignoreCase = true) == true ->
                "That item is already in this collection."
            else -> "Couldn't update the collection."
        }
        error is SecurityException ->
            "Permission denied while updating the collection."
        error.message.isNullOrBlank() ->
            "Couldn't update the collection."
        else ->
            "Couldn't update the collection: ${error.message?.take(80)}"
    }

    /** User long-pressed an item — enter selection mode and select it. */
    fun enterSelectionAndToggleBook(itemId: Long) {
        val current = _uiState.value.selectionState
        _uiState.value = _uiState.value.copy(
            selectionState = current.copy(isActive = true).toggleBook(itemId)
        )
    }

    /** User long-pressed a series shelf — enter selection mode and select it. */
    fun enterSelectionAndToggleSeries(seriesName: String) {
        val current = _uiState.value.selectionState
        _uiState.value = _uiState.value.copy(
            selectionState = current.copy(isActive = true).toggleSeries(seriesName)
        )
    }

    /** Toggle selection of a single book (assumes already in selection mode). */
    fun toggleBookSelection(itemId: Long) {
        val current = _uiState.value.selectionState
        _uiState.value = _uiState.value.copy(
            selectionState = current.toggleBook(itemId)
        )
    }

    /** Toggle selection of a whole series shelf. */
    fun toggleSeriesSelection(seriesName: String) {
        val current = _uiState.value.selectionState
        _uiState.value = _uiState.value.copy(
            selectionState = current.toggleSeries(seriesName)
        )
    }

    /** Select every item in the library. */
    fun selectAll() {
        val current = _uiState.value.selectionState
        val entries = _uiState.value.libraryEntries
        _uiState.value = _uiState.value.copy(
            selectionState = current.selectAll(entries)
        )
    }

    /** Clear selection but remain in selection mode (tap again to exit). */
    fun clearSelection() {
        val current = _uiState.value.selectionState
        _uiState.value = _uiState.value.copy(
            selectionState = if (current.hasSelection) current.clearSelections() else current.exit()
        )
    }

    /** Fully exit selection mode (e.g. on back press). */
    fun exitSelectionMode() {
        _uiState.value = _uiState.value.copy(
            selectionState = _uiState.value.selectionState.exit()
        )
    }

    /** Show the Export to Kindle bottom sheet. */
    fun showKindleExport() {
        _uiState.value = _uiState.value.copy(showKindleExportSheet = true)
    }

    /** Dismiss the Export to Kindle bottom sheet. */
    fun dismissKindleExport() {
        _uiState.value = _uiState.value.copy(showKindleExportSheet = false)
    }

    /** Enqueue the Kindle export worker via the bulk-export API endpoint. */
    fun sendToKindle() {
        val request = KindleExportRequestBuilder.build(
            selectedItemIds = _uiState.value.selectionState.selectedItemIds,
            selectedSeriesNames = _uiState.value.selectionState.selectedSeriesNames,
            libraryEntries = _uiState.value.libraryEntries,
        ) ?: return

        viewModelScope.launch {
            val apiResponse = bulkExportApi.createBulkExport(
                com.forgeandfable.domain.export.BulkExportRequest(
                    bookIds = request.itemIds.map { it.toString() },
                ),
            )
            when (apiResponse) {
                is BulkExportResponse.Success -> {
                    snackbarController.show("Sending ${request.itemIds.size} book(s) to Kindle…")
                    observeKindleExportWork(apiResponse.workId)
                }
                is BulkExportResponse.Error -> {
                    snackbarController.show("Export failed: ${apiResponse.reason}")
                }
            }
        }

        dismissKindleExport()
        exitSelectionMode()
    }

    /** Poll WorkManager for export job progress and surface it in UI state. */
    private fun observeKindleExportWork(workId: java.util.UUID) {
        viewModelScope.launch {
            WorkManager.getInstance(appContext)
                .getWorkInfoByIdFlow(workId)
                .collect { info ->
                    if (info == null) return@collect
                    val status = KindleExportWorker.parseStatus(info)
                    _uiState.value = _uiState.value.copy(kindleExportStatus = status)
                    if (status?.isComplete == true) {
                        when (status.state) {
                            KindleExportStatus.State.DONE -> {
                                snackbarController.show(
                                    "Sent ${status.successCount}/${status.totalBooks} book(s) to Kindle"
                                )
                            }
                            KindleExportStatus.State.FAILED -> {
                                snackbarController.show(
                                    "Kindle export failed: ${status.failures.size} book(s) failed"
                                )
                            }
                            else -> { /* no-op */ }
                        }
                    }
                }
        }
    }

    /**
     * Poll the bulk export API directly (GET /api/exports/:jobId) every 2 seconds.
     *
     * This is the frontend polling path used when observing a job that was
     * created elsewhere or when WorkManager observation is not desired.
     * Polling stops automatically once the job reaches a terminal state.
     */
    fun observeExportJobPolling(jobId: String) {
        viewModelScope.launch {
            com.forgeandfable.domain.export.exportPollingFlow(
                jobId = jobId,
                intervalMillis = 2_000L,
                fetch = { id -> bulkExportApi.getExportStatus(id) },
            ).collect { status ->
                _uiState.value = _uiState.value.copy(kindleExportStatus = status)
                if (status.isComplete) {
                    when (status.state) {
                        KindleExportStatus.State.DONE ->
                            snackbarController.show(
                                "Sent ${status.successCount}/${status.totalBooks} book(s) to Kindle"
                            )
                        KindleExportStatus.State.FAILED ->
                            snackbarController.show(
                                "Kindle export failed: ${status.failures.size} book(s) failed"
                            )
                        else -> { /* no-op */ }
                    }
                }
            }
        }
    }

    /** Dismiss the Kindle export status card. */
    fun dismissKindleExportStatus() {
        _uiState.value = _uiState.value.copy(kindleExportStatus = null)
    }

    /** Retry a failed Kindle export with the same items via the bulk-export API. */
    fun retryKindleExport() {
        val status = _uiState.value.kindleExportStatus ?: return
        val failedIds = status.failures.map { it.bookId }
        if (failedIds.isEmpty()) return

        viewModelScope.launch {
            val apiResponse = bulkExportApi.createBulkExport(
                com.forgeandfable.domain.export.BulkExportRequest(
                    bookIds = failedIds.map { it.toString() },
                ),
            )
            when (apiResponse) {
                is BulkExportResponse.Success -> {
                    snackbarController.show("Retrying ${failedIds.size} failed book(s)…")
                    observeKindleExportWork(apiResponse.workId)
                }
                is BulkExportResponse.Error -> {
                    snackbarController.show(apiResponse.reason)
                }
            }
        }
    }
}

private fun List<LibraryWithProgress>.filterByCategory(category: MediaType?): List<LibraryWithProgress> {
    if (category == null) return this
    return filter { it.item.mediaType == category }
}

private fun LibraryUiState.applyFilters(allItems: List<LibraryWithProgress>): LibraryUiState {
    val categoryItems = allItems.filterByCategory(selectedCategory)
    val items = categoryItems.filterForLibrary(finishedFilter)
    val inProgress = categoryItems.filter { wp ->
        wp.progress != null && !wp.isFinishedForLibrary()
    }
    return copy(
        allItems = allItems,
        items = items,
        libraryEntries = LibrarySeriesMapper.libraryEntriesFor(items),
        inProgressItems = inProgress,
        isLoading = false,
    ).withCollectionShelves()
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
