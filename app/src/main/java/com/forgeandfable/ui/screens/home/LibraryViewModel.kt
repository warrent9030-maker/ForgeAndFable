package com.forgeandfable.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.TorBoxRemoteItem
import com.forgeandfable.data.repository.TorBoxAudioPart
import com.forgeandfable.data.repository.TorBoxAudioParts
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.player.ForgePlayerManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryUiState(
    val items: List<LibraryWithProgress> = emptyList(),
    val libraryEntries: List<LibraryDisplayEntry> = emptyList(),
    val inProgressItems: List<LibraryWithProgress> = emptyList(),
    val isLoading: Boolean = true,
    val nowPlayingItemId: Long? = null,
    val isPlaying: Boolean = false,
    val torBoxInboxItems: List<TorBoxRemoteItem> = emptyList(),
    val torBoxInboxLoading: Boolean = false,
    val torBoxInboxEnabled: Boolean = false,
    val torBoxInboxError: String? = null,
    val torBoxAddedItemId: String? = null,
    val torBoxDownloadingId: String? = null,
    val torBoxDownloadProgress: Float? = null,
    val torBoxDownloadError: String? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
    private val torBoxRepository: TorBoxRepository,
    private val userSettingsDao: UserSettingsDao,
    private val tokenProvider: TokenProvider,
    private val appStorageDownloader: AppStorageDownloader,
    val playerManager: ForgePlayerManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()
    init {
        viewModelScope.launch {
            libraryRepository.observeAll().collect { items ->
                val inProgress = items.filter { wp ->
                    wp.progress != null && !wp.progress.isCompleted
                }
                _uiState.value = _uiState.value.copy(
                    items = items,
                    libraryEntries = LibrarySeriesMapper.libraryEntriesFor(items),
                    inProgressItems = inProgress,
                    isLoading = false,
                )
            }
        }

        viewModelScope.launch {
            userSettingsDao.observe().collect { settings ->
                val torBoxEnabled = settings?.torBoxEnabled == true
                val current = _uiState.value
                _uiState.value = current.copy(
                    torBoxInboxEnabled = torBoxEnabled,
                    torBoxInboxItems = if (torBoxEnabled) current.torBoxInboxItems else emptyList(),
                    torBoxInboxError = if (torBoxEnabled) current.torBoxInboxError else null,
                    torBoxInboxLoading = if (torBoxEnabled) current.torBoxInboxLoading else false,
                )
                if (torBoxEnabled) {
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
            )
            _uiState.value = _uiState.value.copy(nowPlayingItemId = item.id)
        }

    }

    fun loadTorBoxInbox() {
        viewModelScope.launch {
            val token = tokenProvider.getToken()
            if (token.isNullOrBlank()) {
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
            torBoxRepository.fetchRemoteInboxItems(bypassCache = true).fold(
                onSuccess = { remoteItems ->
                    val browseableBooks = torBoxRepository.filterBrowseableBookRemoteItems(remoteItems)
                    _uiState.value = _uiState.value.copy(
                        torBoxInboxItems = browseableBooks,
                        torBoxInboxLoading = false,
                        torBoxInboxError = if (browseableBooks.isEmpty()) {
                            "No book or audiobook items found in your debrid inbox."
                        } else {
                            null
                        },
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        torBoxInboxItems = emptyList(),
                        torBoxInboxLoading = false,
                        torBoxInboxError = torBoxFailureMessage(error),
                    )
                },
            )
        }
    }

    fun addTorrentToLibrary(torrent: TorBoxRemoteItem) {
        viewModelScope.launch {
            val items = torBoxRepository.mapRemoteItemToItems(torrent)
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
                    downloadDirectTorBoxSource(enrichedItem)
                    added = true
                }
            }
            if (added) {
                _uiState.value = _uiState.value.copy(
                    torBoxAddedItemId = torrent.sourceType.sourceId(torrent.id),
                )
                delay(2000)
                _uiState.value = _uiState.value.copy(torBoxAddedItemId = null)
            }
        }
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

    private fun groupedPartFileName(item: LibraryItemEntity, index: Int, part: TorBoxAudioPart): String {
        val extension = part.displayName.substringAfterLast('.', missingDelimiterValue = "")
            .takeIf { it.isNotBlank() }
            ?.let { ".$it" }
            ?: when (part.format) {
                MediaFormat.MP3 -> ".mp3"
                MediaFormat.M4B -> ".m4b"
                MediaFormat.OGG -> ".ogg"
                MediaFormat.AAC -> ".aac"
                else -> ""
            }
        val partName = part.displayName.substringBeforeLast('.').ifBlank { "Part ${index + 1}" }
        return "${item.title} ${"%03d".format(index + 1)} $partName$extension"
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
}
