package com.forgeandfable.ui.screens.reader

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.billing.EntitlementRepository
import com.forgeandfable.domain.billing.MediaMode
import com.forgeandfable.domain.billing.TrialStatus
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.epub.EpubParseResult
import com.forgeandfable.domain.epub.EpubParser
import com.forgeandfable.domain.epub.ReaderCssProvider
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.mobi.MobiParser
import com.forgeandfable.domain.pdf.PdfPageRenderer
import com.forgeandfable.domain.pdf.PdfPaging
import com.forgeandfable.domain.reader.ReaderNavigation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject

data class ReaderUiState(
    val item: LibraryItemEntity? = null,
    val progress: ProgressEntity? = null,
    val chapterIndex: Int = 0,
    val totalChapters: Int = 0,
    val chapterTitle: String = "Loading…",
    val chapterContent: String = "",     // HTML or plain text per chapter
    val epubCss: String = "",
    val epubBaseUrl: String = "",
    val epubResourceDirectory: String? = null,
    val epubChapterHref: String = "",
    val epubScrollFraction: Double = 0.0,
    val epubScrollRequestId: Long = 0L,
    val epubIsRtl: Boolean = false,
    val fontSize: Int = 16,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val pdfBitmap: Bitmap? = null,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val highlights: List<HighlightEntity> = emptyList(),
    val isLoading: Boolean = true,
    val isAudio: Boolean = false,
    val accessDenied: Boolean = false,
    val accessMessage: String = "",
    val error: String? = null,
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val userSettingsDao: UserSettingsDao,
    private val epubParser: EpubParser,
    private val mobiParser: MobiParser,
    private val readerCssProvider: ReaderCssProvider,
    private val pdfPageRenderer: PdfPageRenderer,
    private val entitlementRepository: EntitlementRepository,
    private val playerManager: ForgePlayerManager,
) : ViewModel() {

    private val itemId: Long = savedStateHandle.get<Long>("itemId") ?: 0L
    private val leaseOwner = Any() // This navigation entry, never persisted in SavedStateHandle.

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()
    private var epubSession: EpubParseResult.Success? = null
    private var progressSaveJob: Job? = null
    private var loadJob: Job? = null
    private var closed = false

    init {
        // A new navigation entry (including process restoration) must authorize
        // anew. Rotation reuses this ViewModel and does not execute this again.
        loadItem()
        observeBookmarks()
    }

    private fun observeBookmarks() {
        viewModelScope.launch {
            libraryRepository.observeBookmarks(itemId).collect { bookmarks ->
                _uiState.value = _uiState.value.copy(bookmarks = bookmarks)
            }
        }
        viewModelScope.launch {
            libraryRepository.observeHighlights(itemId).collect { highlights ->
                _uiState.value = _uiState.value.copy(highlights = highlights)
            }
        }
    }

    private fun loadItem() {
        loadJob?.cancel()
        closed = false
        loadJob = viewModelScope.launch {
            val item = libraryRepository.getById(itemId)
            if (item == null) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Item not found",
                )
                return@launch
            }

            if (item.mediaType != MediaType.AUDIOBOOK && !authorizeOpening()) return@launch
            val progress = libraryRepository.getProgress(itemId)

            _uiState.value = _uiState.value.copy(
                item = item,
                progress = progress,
                isAudio = item.mediaType == MediaType.AUDIOBOOK,
            )

            when {
                // EPUB — parse and load first chapter
                item.format == MediaFormat.EPUB -> loadEpub(item, progress)
                item.format == MediaFormat.MOBI -> loadMobi(item, progress)
                // PDF — prepare page count
                item.format == MediaFormat.PDF -> loadPdf(item, progress)
                // Audio — no reader, just metadata
                item.mediaType == MediaType.AUDIOBOOK -> _uiState.value =
                    _uiState.value.copy(isLoading = false)
                // Unsupported ebook formats must not fall through with isLoading=true.
                else -> _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = unsupportedReaderFormatMessage(item.format),
                )
            }
            if (_uiState.value.error != null) {
                entitlementRepository.endSession(itemId, MediaMode.READER, leaseOwner)
            }
        }
    }

    private suspend fun authorizeOpening(): Boolean {
        if (closed) return false
        // Mode changes stop the old audio before acquiring the reader lease.
        // A scoped audio end cannot accidentally terminate this reader lease.
        if (!entitlementRepository.hasSession(itemId, MediaMode.READER, leaseOwner)) playerManager.pauseForModeSwitch()
        val allowed = entitlementRepository.authorizeSession(itemId, MediaMode.READER, leaseOwner)
        if (closed) {
            entitlementRepository.endSession(itemId, MediaMode.READER, leaseOwner)
            return false
        }
        val message = when (entitlementRepository.state.value.trialStatus) {
            TrialStatus.EXPIRED -> "Your trial has ended. Unlock lifetime access to open this book. Your books and progress are safe."
            TrialStatus.UNAVAILABLE -> "Reading access could not be verified. Restore your purchase or try again. Your books and progress are safe."
            else -> "Start your free trial or unlock lifetime access to open this book. Your books and progress are safe."
        }
        _uiState.value = _uiState.value.copy(accessDenied = !allowed, accessMessage = message, isLoading = allowed)
        return allowed
    }

    /** Backgrounding/rotation alone retain the lease; a mode switch does not. */
    fun onReaderResumed() {
        if (loadJob?.isActive == true || _uiState.value.isAudio) return
        if (closed) {
            retry()
            return
        }
        if (entitlementRepository.hasSession(itemId, MediaMode.READER, leaseOwner)) return
        retry()
    }

    private fun allowReaderInteraction(): Boolean {
        if (closed || _uiState.value.accessDenied || _uiState.value.isLoading) return false
        if (!entitlementRepository.hasSession(itemId, MediaMode.READER, leaseOwner)) {
            // Audio may have been started from Bluetooth while this entry was
            // visible. Its new mode ended the reader's lease; authorize again.
            onReaderResumed()
            return false
        }
        return true
    }

    private suspend fun loadEpub(item: LibraryItemEntity, progress: ProgressEntity?) {
        val path = item.localFilePath
        if (path == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "EPUB file is not downloaded yet",
            )
            return
        }
        val file = File(path)
        if (!file.isFile || !file.canRead()) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "The downloaded EPUB file is missing or unreadable.",
            )
            return
        }
        val parsed = withTimeoutOrNull(EPUB_PARSE_TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                epubParser.parse(path)
            }
        }
        if (parsed == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "This EPUB is taking too long to open. The file may be damaged or unusually large.",
            )
            return
        }
        when (parsed) {
            is EpubParseResult.Error -> {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = parsed.message,
                )
            }
            is EpubParseResult.Success -> applyReflowableBook(parsed, progress)
        }
    }

    private suspend fun loadMobi(item: LibraryItemEntity, progress: ProgressEntity?) {
        val path = item.localFilePath
        if (path.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "MOBI file is not downloaded yet.",
            )
            return
        }
        val parsed = withTimeoutOrNull(MOBI_PARSE_TIMEOUT_MS) {
            mobiParser.parse(path)
        }
        if (parsed == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "This MOBI is taking too long to open. The file may be damaged or use unsupported compression.",
            )
            return
        }
        when (parsed) {
            is EpubParseResult.Error -> _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = parsed.message,
            )
            is EpubParseResult.Success -> applyReflowableBook(parsed, progress)
        }
    }

    private suspend fun applyReflowableBook(
        parsed: EpubParseResult.Success,
        progress: ProgressEntity?,
    ) {
        epubSession = parsed
        val settings = userSettingsDao.get() ?: UserSettingsEntity()
        // A mirrored position carries a trustworthy fraction but a chapter index
        // written without knowledge of this book's spine, so derive the chapter
        // from the fraction instead of believing the stored index.
        val chapterIndex = if (progress?.mirroredFromItemId != null) {
            ReaderNavigation.chapterForProgress(progress.progress, parsed.chapters.size)
        } else {
            ReaderNavigation.clampChapter(progress?.chapterIndex ?: 0, parsed.chapters.size)
        }
        val chapter = parsed.chapters[chapterIndex]
        _uiState.value = _uiState.value.copy(
            chapterIndex = chapterIndex,
            totalChapters = parsed.chapters.size,
            chapterTitle = chapter.title,
            chapterContent = chapter.html,
            epubCss = readerCssProvider.generateCss(
                settings = settings,
                direction = if (parsed.isRightToLeft) "rtl" else "ltr",
            ),
            epubBaseUrl = parsed.resourceBaseUrl,
            epubResourceDirectory = parsed.resourceDirectory,
            epubChapterHref = chapter.href,
            epubIsRtl = parsed.isRightToLeft,
            epubScrollFraction = ReaderNavigation.scrollFractionForProgress(
                progress = progress?.progress ?: 0.0,
                chapterIndex = chapterIndex,
                totalChapters = parsed.chapters.size,
            ),
            epubScrollRequestId = _uiState.value.epubScrollRequestId + 1L,
            fontSize = settings.fontSize,
            currentPage = 0,
            totalPages = 0,
            pdfBitmap = null,
            isLoading = false,
            error = null,
        )
        saveProgress()
    }

    private suspend fun loadPdf(item: LibraryItemEntity, progress: ProgressEntity?) {
        val path = item.localFilePath
        if (path == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "PDF file is not downloaded yet",
            )
            return
        }
        renderPdfPage(
            path = path,
            requestedPage = progress?.currentPage?.takeIf { it > 0 } ?: 1,
            initial = true,
            // A mirrored row may have been written before this PDF's page count
            // was known, so keep the fraction to re-derive the page once the
            // document reports its true length.
            derivedFromProgress = progress?.progress?.takeIf { progress.mirroredFromItemId != null },
        )
    }

    private suspend fun renderPdfPage(
        path: String,
        requestedPage: Int,
        initial: Boolean = false,
        derivedFromProgress: Double? = null,
    ) {
        runCatching {
            pdfPageRenderer.renderPage(path, requestedPage)
        }.fold(
            onSuccess = { page ->
                // The first render is what tells us how many pages the document
                // has. Only now can a mirrored fraction be turned into a page,
                // so jump there before publishing state or saving progress —
                // otherwise the save below would overwrite the mirror with page 1.
                if (derivedFromProgress != null) {
                    val target = PdfPaging.pageForProgress(derivedFromProgress, page.totalPages)
                    if (target != page.pageNumber) {
                        renderPdfPage(path, target, initial)
                        return@fold
                    }
                }
                _uiState.value = _uiState.value.copy(
                    chapterTitle = "Page ${page.pageNumber}",
                    chapterContent = "",
                    totalChapters = 0,
                    epubCss = "",
                    epubBaseUrl = "",
                    currentPage = page.pageNumber,
                    totalPages = page.totalPages,
                    pdfBitmap = page.bitmap,
                    isLoading = false,
                    error = null,
                )
                saveProgress()
            },
            onFailure = { error ->
                val message = when {
                    error is SecurityException -> "Encrypted PDFs are not supported yet."
                    error.message?.contains("password", ignoreCase = true) == true ->
                        "Encrypted PDFs are not supported yet."
                    else -> "Failed to load PDF: ${error.message ?: "unknown error"}"
                }
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = message,
                )
            },
        )
        if (initial && _uiState.value.totalPages <= 0 && _uiState.value.error == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "PDF contains no pages.",
            )
        }
    }

    fun nextPage() {
        val state = _uiState.value
        when {
            state.totalChapters > 0 -> goToChapter(state.chapterIndex + 1)
            state.totalPages > 0 -> goToPdfPage(state.currentPage + 1)
        }
    }

    fun previousPage() {
        val state = _uiState.value
        when {
            state.totalChapters > 0 -> goToChapter(state.chapterIndex - 1)
            state.totalPages > 0 -> goToPdfPage(state.currentPage - 1)
        }
    }

    fun updateEpubScrollFraction(fraction: Double) {
        if (!allowReaderInteraction()) return
        _uiState.value = _uiState.value.copy(
            epubScrollFraction = fraction.coerceIn(0.0, 1.0),
        )
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            delay(PROGRESS_SAVE_DEBOUNCE_MS)
            saveProgressNow()
        }
    }

    fun retry() {
        epubSession = null
        _uiState.value = _uiState.value.copy(isLoading = true, error = null, accessDenied = false)
        loadItem()
    }

    /**
     * Live-adjusts the reader font size by [delta] points, persists it as the
     * app-wide reading preference, and regenerates the EPUB stylesheet so the
     * change is visible immediately without leaving the reader.
     */
    fun adjustFontSize(delta: Int) {
        val state = _uiState.value
        val newSize = (state.fontSize + delta).coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
        if (newSize == state.fontSize) return
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            val updated = settings.copy(fontSize = newSize)
            userSettingsDao.upsert(updated)
            _uiState.value = _uiState.value.copy(
                fontSize = newSize,
                epubCss = readerCssProvider.generateCss(
                    settings = updated,
                    direction = if (_uiState.value.epubIsRtl) "rtl" else "ltr",
                ),
            )
        }
    }

    fun addBookmark(note: String = "") {
        val state = _uiState.value
        val item = state.item ?: return
        viewModelScope.launch {
            libraryRepository.addOrUpdateBookmark(
                BookmarkEntity(
                    libraryItemId = item.id,
                    mediaType = item.mediaType,
                    positionMs = 0L,
                    chapterIndex = state.chapterIndex.coerceAtLeast(0),
                    pageNumber = state.currentPage.coerceAtLeast(0),
                    scrollFraction = state.epubScrollFraction,
                    label = bookmarkLabel(state),
                    note = note,
                ),
                toleranceMs = 0L,
            )
        }
    }

    fun updateBookmarkNote(bookmark: BookmarkEntity, note: String) {
        viewModelScope.launch {
            libraryRepository.updateBookmark(bookmark.copy(note = note))
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteBookmark(bookmarkId)
        }
    }

    fun jumpToBookmark(bookmark: BookmarkEntity) {
        when {
            _uiState.value.totalChapters > 0 -> goToChapter(
                requestedIndex = bookmark.chapterIndex,
                scrollFraction = bookmark.scrollFraction,
            )
            _uiState.value.totalPages > 0 -> goToPdfPage(bookmark.pageNumber)
        }
    }

    fun addHighlight(selectedText: String, note: String = "") {
        val state = _uiState.value
        val item = state.item ?: return
        val cleaned = selectedText.trim()
        if (cleaned.isBlank()) return
        viewModelScope.launch {
            libraryRepository.addHighlight(
                HighlightEntity(
                    libraryItemId = item.id,
                    chapterIndex = state.chapterIndex.coerceAtLeast(0),
                    pageNumber = state.currentPage.coerceAtLeast(0),
                    selectedText = cleaned,
                    locator = when {
                        state.totalChapters > 0 -> "chapter:${state.chapterIndex};scroll:${state.epubScrollFraction}"
                        state.totalPages > 0 -> "page:${state.currentPage}"
                        else -> ""
                    },
                    note = note,
                ),
            )
        }
    }

    fun updateHighlightNote(highlight: HighlightEntity, note: String) {
        viewModelScope.launch {
            libraryRepository.updateHighlight(highlight.copy(note = note))
        }
    }

    fun deleteHighlight(highlightId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteHighlight(highlightId)
        }
    }

    private fun goToChapter(requestedIndex: Int, scrollFraction: Double = 0.0) {
        if (!allowReaderInteraction()) return
        val state = _uiState.value
        val parsed = epubSession ?: return
        val chapterIndex = ReaderNavigation.clampChapter(requestedIndex, parsed.chapters.size)
        if (chapterIndex == state.chapterIndex) {
            _uiState.value = state.copy(
                epubScrollFraction = scrollFraction.coerceIn(0.0, 1.0),
                epubScrollRequestId = state.epubScrollRequestId + 1L,
            )
            return
        }
        val chapter = parsed.chapters[chapterIndex]
        _uiState.value = _uiState.value.copy(
            chapterIndex = chapterIndex,
            totalChapters = parsed.chapters.size,
            chapterTitle = chapter.title,
            chapterContent = chapter.html,
            epubBaseUrl = parsed.resourceBaseUrl,
            epubResourceDirectory = parsed.resourceDirectory,
            epubChapterHref = chapter.href,
            epubScrollFraction = scrollFraction.coerceIn(0.0, 1.0),
            epubScrollRequestId = state.epubScrollRequestId + 1L,
        )
        saveProgress()
    }

    private fun goToPdfPage(requestedPage: Int) {
        if (!allowReaderInteraction()) return
        val path = _uiState.value.item?.localFilePath ?: return
        val page = PdfPaging.clampPage(requestedPage, _uiState.value.totalPages)
        if (page == _uiState.value.currentPage) return
        viewModelScope.launch {
            renderPdfPage(path, page)
        }
    }

    private fun saveProgress() {
        viewModelScope.launch {
            saveProgressNow()
        }
    }

    private suspend fun saveProgressNow() {
        val state = _uiState.value
        state.item ?: return
        if (state.totalChapters > 0) {
            libraryRepository.saveProgress(
                itemId = itemId,
                progress = ReaderNavigation.progressForChapter(
                    chapterIndex = state.chapterIndex,
                    totalChapters = state.totalChapters,
                    scrollFraction = state.epubScrollFraction,
                ),
                chapterIndex = state.chapterIndex,
                currentChapter = state.chapterTitle,
            )
        } else if (state.totalPages > 0) {
            libraryRepository.saveProgress(
                itemId = itemId,
                progress = PdfPaging.normalizedProgress(state.currentPage, state.totalPages),
                currentPage = state.currentPage,
            )
        }
    }

    private fun bookmarkLabel(state: ReaderUiState): String =
        when {
            state.totalChapters > 0 -> state.chapterTitle.ifBlank { "Chapter ${state.chapterIndex + 1}" }
            state.totalPages > 0 -> "Page ${state.currentPage}"
            else -> state.item?.title.orEmpty()
        }

    fun close() {
        closed = true
        loadJob?.cancel()
        entitlementRepository.endSession(itemId, MediaMode.READER, leaseOwner)
        progressSaveJob?.cancel()
        saveProgress()
        cleanupEpubResources()
    }

    override fun onCleared() {
        closed = true
        entitlementRepository.endSession(itemId, MediaMode.READER, leaseOwner)
        cleanupEpubResources()
        super.onCleared()
    }

    private fun cleanupEpubResources() {
        epubSession = null
        _uiState.value.epubResourceDirectory?.let { directory ->
            runCatching { File(directory).deleteRecursively() }
        }
    }

    private companion object {
        const val MIN_FONT_SIZE = 12
        const val MAX_FONT_SIZE = 28
        const val EPUB_PARSE_TIMEOUT_MS = 30_000L
        const val MOBI_PARSE_TIMEOUT_MS = 30_000L
        const val PROGRESS_SAVE_DEBOUNCE_MS = 750L
    }
}

internal fun unsupportedReaderFormatMessage(format: MediaFormat): String =
    when (format) {
        MediaFormat.AZW3 ->
            "AZW3 books are downloaded, but the reader does not support AZW3 yet. Choose an EPUB or PDF source."
        else -> "The reader does not support ${format.name} files yet. Choose an EPUB or PDF source."
    }

