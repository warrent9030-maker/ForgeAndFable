package com.forgeandfable.ui.screens.reader

import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.showsPauseButton
import kotlinx.coroutines.flow.update
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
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
import com.forgeandfable.domain.epub.EpubParseResult
import com.forgeandfable.domain.epub.EpubParser
import com.forgeandfable.domain.epub.EpubTocEntry
import com.forgeandfable.domain.epub.spineToc
import com.forgeandfable.domain.epub.ReaderCssProvider
import com.forgeandfable.domain.epub.ReaderFontFamily
import com.forgeandfable.domain.epub.ReaderFontSize
import com.forgeandfable.domain.epub.ReaderLineSpacing
import com.forgeandfable.domain.epub.ReaderMargin
import com.forgeandfable.domain.epub.ReaderTheme
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.player.SleepTimerPreset
import com.forgeandfable.domain.readaloud.ReadAloudBook
import com.forgeandfable.domain.readaloud.ReadAloudController
import com.forgeandfable.domain.readaloud.ReadAloudPreferences
import com.forgeandfable.domain.readaloud.ReadAloudState
import com.forgeandfable.domain.mobi.MobiParser
import com.forgeandfable.domain.pdf.PdfOutlineParser
import com.forgeandfable.domain.pdf.PdfPageRenderer
import com.forgeandfable.domain.pdf.PdfPaging
import com.forgeandfable.domain.reader.BookSearch
import com.forgeandfable.domain.reader.BookSearchHit
import com.forgeandfable.domain.reader.EpubTextLocator
import com.forgeandfable.domain.reader.SearchableChapter
import com.forgeandfable.domain.reader.HighlightColor
import com.forgeandfable.domain.reader.HighlightMarkdownExporter
import com.forgeandfable.domain.reader.ReaderNavigation
import com.forgeandfable.ui.components.EpubScrollTarget
import com.forgeandfable.ui.components.epubResourceRoot
import com.forgeandfable.ui.components.EpubSelection
import com.forgeandfable.ui.components.EpubSelectionAction
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val fontSize: Int = ReaderFontSize.DEFAULT,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.INTER,
    val readerTheme: ReaderTheme = ReaderTheme.DARK,
    val readerMargin: ReaderMargin = ReaderMargin.NORMAL,
    val readerLineSpacing: ReaderLineSpacing = ReaderLineSpacing.NORMAL,
    val tapToTurn: Boolean = true,
    val volumeKeysTurn: Boolean = false,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val pdfBitmap: Bitmap? = null,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val highlights: List<HighlightEntity> = emptyList(),
    val highlightEditor: HighlightEditorState? = null,
    /** With [epubScrollRequestId], scrolls here instead of to [epubScrollFraction]. */
    val epubScrollTarget: EpubScrollTarget? = null,
    val toc: List<EpubTocEntry> = emptyList(),
    /** Display title per chapter position, preferring the book's own contents. */
    val chapterTitles: List<String> = emptyList(),
    val search: ReaderSearchState = ReaderSearchState(),
    val isLoading: Boolean = true,
    val isAudio: Boolean = false,
    val error: String? = null,
    /**
     * Whether trying again could help. Unsupported formats, DRM and missing
     * files fail the same way every time, so they get no Retry button.
     */
    val errorRetryable: Boolean = false,
)

data class ReaderSearchState(
    val query: String = "",
    val isSearching: Boolean = false,
    val hits: List<BookSearchHit> = emptyList(),
    val truncated: Boolean = false,
    /** True once a search for [query] has finished, so "no matches" can be told from "not yet". */
    val completed: Boolean = false,
)

/**
 * The highlight being created from a selection ([highlightId] null, [locator]
 * set) or edited ([highlightId] set).
 */
data class HighlightEditorState(
    val highlightId: Long?,
    val text: String,
    val locator: EpubTextLocator?,
    val color: HighlightColor,
    val note: String,
    val focusNote: Boolean,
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
    private val snackbarController: SnackbarController,
    private val readAloudController: ReadAloudController,
    private val playerManager: ForgePlayerManager,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    /** Read-aloud state for any book; the screen shows its controls when it is this one. */
    val readAloud: StateFlow<ReadAloudState> = readAloudController.state

    private val itemId: Long = savedStateHandle.get<Long>("itemId") ?: 0L
    private val pagePreferences = ReaderThemePreferences.from(appContext)

    // Seeded before init so the first generateCss call already uses the saved
    // page style; loading it afterwards would flash the default on every open.
    private val _uiState = MutableStateFlow(
        ReaderUiState(
            readerTheme = pagePreferences.read(),
            readerMargin = pagePreferences.readMargin(),
            readerLineSpacing = pagePreferences.readLineSpacing(),
            tapToTurn = pagePreferences.readTapToTurn(),
            volumeKeysTurn = pagePreferences.readVolumeKeysTurn(),
        ),
    )
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()
    private var epubSession: EpubParseResult.Success? = null
    private var progressSaveJob: Job? = null
    /** The PDF page being rendered for the latest tap; null once it is on screen. */
    private var pdfPendingPage: Int? = null
    private var pdfRenderJob: Job? = null
    private var searchJob: Job? = null
    private val typographySaveMutex = Mutex()
    // Built off the main thread on the first search and reused; a reload clears it.
    @Volatile private var searchableChapters: List<SearchableChapter>? = null

    init {
        loadItem()
        observeBookmarks()
        followReadAloud()
    }

    /**
     * Keeps the page with the voice: when read-aloud moves on to the next
     * chapter while the page shows the one it just finished, open the new one.
     * A reader who has browsed elsewhere is left where they are.
     */
    private fun followReadAloud() {
        viewModelScope.launch {
            var previous: ReadAloudState? = null
            readAloudController.state.collect { state ->
                val last = previous
                previous = state
                if (state.error != null && state.error != last?.error) snackbarController.show(state.error)
                if (state.itemId != itemId) return@collect
                val prior = last?.takeIf { it.itemId == itemId } ?: return@collect
                if (state.chapterIndex != prior.chapterIndex && _uiState.value.chapterIndex == prior.chapterIndex) {
                    goToChapter(state.chapterIndex)
                }
            }
        }
    }

    /**
     * Starts reading this book aloud from the sentence at [visibleTextOffset],
     * the first text on screen; without it, from the scroll position.
     */
    fun startReadAloud(visibleTextOffset: Int?) {
        val state = _uiState.value
        val item = state.item ?: return
        val parsed = epubSession ?: return
        val chapter = parsed.chapters.getOrNull(state.chapterIndex) ?: return
        viewModelScope.launch {
            val offset = visibleTextOffset ?: withContext(Dispatchers.Default) {
                (BookSearch.chapterText(chapter.html).length * state.epubScrollFraction).toInt()
            }
            readAloudController.start(
                book = ReadAloudBook(
                    itemId = item.id,
                    title = item.title,
                    author = item.author,
                    chapterHtml = parsed.chapters.map { it.html },
                    chapterTitles = state.chapterTitles.ifEmpty { parsed.chapters.map { it.title } },
                ),
                chapterIndex = state.chapterIndex,
                textOffset = offset,
            )
        }
    }

    fun toggleReadAloud() = readAloudController.togglePlayPause()

    fun stopReadAloud() = readAloudController.stop()

    fun nextSentence() = readAloudController.nextSentence()

    fun previousSentence() = readAloudController.previousSentence()

    fun cycleReadAloudRate() =
        readAloudController.setSpeechRate(ReadAloudPreferences.nextRate(readAloud.value.speechRate))

    fun setReadAloudSleepTimer(preset: SleepTimerPreset) = readAloudController.setSleepTimer(preset)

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
        viewModelScope.launch {
            val item = libraryRepository.getById(itemId)
            if (item == null) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Item not found",
                )
                return@launch
            }

            val progress = libraryRepository.getProgress(itemId)
            // Opening the book is the "recently opened" moment; page and chapter
            // saves below only move the position.
            libraryRepository.markOpened(itemId)

            _uiState.value = _uiState.value.copy(
                item = item,
                progress = progress,
                isAudio = item.mediaType == MediaType.AUDIOBOOK,
            )

            when {
                // EPUB — parse and load first chapter
                item.format == MediaFormat.EPUB -> loadEpub(item, progress)
                // MOBI, AZW3 (KF8) and joint MOBI/KF8 files share the Kindle parser.
                item.format == MediaFormat.MOBI || item.format == MediaFormat.AZW3 -> loadMobi(item, progress)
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
        }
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
                errorRetryable = true,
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
                error = "This ${item.format.name} book is not downloaded yet.",
            )
            return
        }
        val parsed = withTimeoutOrNull(MOBI_PARSE_TIMEOUT_MS) {
            mobiParser.parse(path)
        }
        if (parsed == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "This ${item.format.name} book is taking too long to open. The file may be damaged or use unsupported compression.",
                errorRetryable = true,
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
        // The WebView only reads resources under app storage; a book unpacked
        // anywhere else — or whose resources are already gone — is an error,
        // not a crash.
        if (epubResourceRoot(parsed.resourceDirectory, appContext.filesDir) == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "This book's resources could not be opened.\nTry re-importing or re-downloading the book.",
            )
            return
        }
        epubSession = parsed
        searchableChapters = null
        val toc = parsed.toc.ifEmpty { spineToc(parsed.chapters) }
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
        val nextState = _uiState.value.copy(
            chapterIndex = chapterIndex,
            totalChapters = parsed.chapters.size,
            chapterTitle = chapter.title,
            chapterContent = chapter.html,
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
            toc = toc,
            chapterTitles = parsed.chapters.mapIndexed { position, spineChapter ->
                toc.firstOrNull { it.chapterIndex == position }?.title
                    ?: spineChapter.title.replace(Regex("""\s+"""), " ").trim()
            },
            fontSize = ReaderFontSize.clamp(settings.fontSize),
            fontFamily = ReaderFontFamily.fromStorageValue(settings.fontFamily),
            currentPage = 0,
            totalPages = 0,
            pdfBitmap = null,
            isLoading = false,
            error = null,
        )
        _uiState.value = nextState.copy(
            epubCss = pageCss(settings, isRtl = parsed.isRightToLeft, state = nextState),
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
        loadPdfOutline(path)
    }

    /**
     * The PDF's own outline, as the reader's contents. `PdfRenderer` exposes no
     * outline, so the file is parsed once per open on a background thread; a
     * document without one simply has no contents button.
     */
    private fun loadPdfOutline(path: String) {
        val pageCount = _uiState.value.totalPages
        if (pageCount <= 0) return
        viewModelScope.launch {
            val outline = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(path)
                    if (!file.isFile || file.length() > MAX_PDF_OUTLINE_BYTES) return@runCatching emptyList()
                    PdfOutlineParser.parse(file.readBytes(), pageCount)
                }.getOrDefault(emptyList())
            }
            if (outline.isEmpty()) return@launch
            _uiState.update { state ->
                if (state.totalPages != pageCount) return@update state
                state.copy(
                    // A PDF entry points at a 0-based page index where an EPUB
                    // one points at a spine chapter; openTocEntry knows which.
                    toc = outline.map { EpubTocEntry(it.title, it.pageNumber - 1, depth = it.depth) },
                )
            }
        }
    }

    /** Repaints the PDF page that is on screen, after the reading theme changed. */
    private fun repaintPdfPage() {
        val state = _uiState.value
        if (state.totalPages <= 0) return
        val path = state.item?.localFilePath ?: return
        val page = state.currentPage
        pdfPendingPage = page
        pdfRenderJob?.cancel()
        pdfRenderJob = viewModelScope.launch {
            renderPdfPage(path, page)
            if (pdfPendingPage == page) pdfPendingPage = null
        }
    }

    /** Jumps to a 1-based PDF page, from the page slider or the page number field. */
    fun goToPage(pageNumber: Int) {
        if (_uiState.value.totalPages <= 0) return
        goToPdfPage(pageNumber)
    }

    private suspend fun renderPdfPage(
        path: String,
        requestedPage: Int,
        initial: Boolean = false,
        derivedFromProgress: Double? = null,
    ) {
        runCatching {
            pdfPageRenderer.renderPage(
                filePath = path,
                pageNumber = requestedPage,
                paperColor = _uiState.value.readerTheme.backgroundColor.toColorInt(),
                inkColor = _uiState.value.readerTheme.textColor.toColorInt(),
            )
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
                // A newer tap replaced this render; that is not a broken PDF.
                if (error is java.util.concurrent.CancellationException) throw error
                val message = when {
                    error is SecurityException -> "Encrypted PDFs are not supported yet."
                    error.message?.contains("password", ignoreCase = true) == true ->
                        "Encrypted PDFs are not supported yet."
                    else -> "Failed to load PDF: ${error.message ?: "unknown error"}"
                }
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = message,
                    errorRetryable = message.startsWith("Failed to load PDF"),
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
            state.totalPages > 0 ->
                goToPdfPage(PdfPaging.stepTarget(state.currentPage, pdfPendingPage, +1, state.totalPages))
        }
    }

    fun previousPage() {
        val state = _uiState.value
        when {
            state.totalChapters > 0 -> goToChapter(state.chapterIndex - 1)
            state.totalPages > 0 ->
                goToPdfPage(PdfPaging.stepTarget(state.currentPage, pdfPendingPage, -1, state.totalPages))
        }
    }

    /**
     * A page turn that ran off the end of the chapter: the next one opens at
     * its top. Nothing happens past the last chapter.
     */
    fun nextChapterFromEnd() {
        val state = _uiState.value
        if (state.chapterIndex < state.totalChapters - 1) goToChapter(state.chapterIndex + 1, scrollFraction = 0.0)
    }

    /** A page turn back from a chapter's start: the previous one opens at its end. */
    fun previousChapterAtEnd() {
        val state = _uiState.value
        if (state.chapterIndex > 0) goToChapter(state.chapterIndex - 1, scrollFraction = 1.0)
    }

    fun setTapToTurn(enabled: Boolean) {
        pagePreferences.writeTapToTurn(enabled)
        _uiState.update { it.copy(tapToTurn = enabled) }
    }

    fun setVolumeKeysTurn(enabled: Boolean) {
        pagePreferences.writeVolumeKeysTurn(enabled)
        _uiState.update { it.copy(volumeKeysTurn = enabled) }
    }

    /** The volume keys stay as volume while read-aloud or an audiobook plays. */
    fun volumeKeysTurnPages(): Boolean = ReaderPageTurns.volumeKeysTurnPages(
        settingOn = _uiState.value.volumeKeysTurn,
        readAloudPlaying = readAloud.value.isPlaying,
        audiobookPlaying = playerManager.playbackState.value.showsPauseButton,
    )

    fun updateEpubScrollFraction(fraction: Double) {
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
        _uiState.value = _uiState.value.copy(isLoading = true, error = null, errorRetryable = false)
        loadItem()
    }

    /**
     * Live-adjusts the reader font size by [delta] points, persists it as the
     * app-wide reading preference, and regenerates the EPUB stylesheet so the
     * change is visible immediately without leaving the reader.
     */
    fun adjustFontSize(delta: Int) {
        val state = _uiState.value
        val newSize = ReaderFontSize.clamp(state.fontSize + delta)
        if (newSize == state.fontSize) return
        _uiState.update { it.copy(fontSize = newSize) }
        persistTypographyAndRestyle()
    }

    /**
     * Switches the reflowable reader's typeface immediately, persists it, and
     * reloads the stylesheet while keeping the current scroll position.
     */
    fun setFontFamily(fontFamily: ReaderFontFamily) {
        if (fontFamily == _uiState.value.fontFamily) return
        _uiState.update { it.copy(fontFamily = fontFamily) }
        persistTypographyAndRestyle()
    }

    /**
     * Saves the latest typography state and regenerates the stylesheet. Saves
     * are serialised so rapid size and family taps cannot overwrite each other
     * with an older snapshot of the settings row.
     */
    private fun persistTypographyAndRestyle() {
        viewModelScope.launch {
            typographySaveMutex.withLock {
                val settings = userSettingsDao.get() ?: UserSettingsEntity()
                val latest = _uiState.value
                val updated = settings.copy(
                    fontSize = ReaderFontSize.clamp(latest.fontSize),
                    fontFamily = latest.fontFamily.storageValue,
                )
                userSettingsDao.upsert(updated)
                _uiState.update {
                    it.copy(
                        epubCss = pageCss(updated, state = it),
                        // The reload should keep the reader's place, not jump back to a highlight.
                        epubScrollTarget = null,
                    )
                }
            }
        }
    }

    fun setReaderTheme(theme: ReaderTheme) {
        pagePreferences.write(theme)
        restylePage { it.copy(readerTheme = theme) }
        // A PDF page is drawn, not styled: repaint the one on screen.
        repaintPdfPage()
    }

    fun setReaderMargin(margin: ReaderMargin) {
        pagePreferences.writeMargin(margin)
        restylePage { it.copy(readerMargin = margin) }
    }

    fun setReaderLineSpacing(lineSpacing: ReaderLineSpacing) {
        pagePreferences.writeLineSpacing(lineSpacing)
        restylePage { it.copy(readerLineSpacing = lineSpacing) }
    }

    /**
     * Applies a page-style change and regenerates the stylesheet. The WebView
     * reloads on the new CSS and scrolls back to the current fraction, as it
     * does for a font-size change, so the reader keeps their place.
     */
    private fun restylePage(change: (ReaderUiState) -> ReaderUiState) {
        _uiState.value = change(_uiState.value)
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            _uiState.value = _uiState.value.copy(
                epubCss = pageCss(settings),
                // The reload should keep the reader's place, not jump back to a highlight.
                epubScrollTarget = null,
            )
        }
    }

    private fun pageCss(
        settings: UserSettingsEntity,
        state: ReaderUiState = _uiState.value,
        isRtl: Boolean = state.epubIsRtl,
    ): String {
        return readerCssProvider.generateCss(
            settings = settings.copy(
                fontSize = state.fontSize,
                fontFamily = state.fontFamily.storageValue,
            ),
            direction = if (isRtl) "rtl" else "ltr",
            theme = state.readerTheme,
            margin = state.readerMargin,
            lineSpacing = state.readerLineSpacing,
        )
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

    fun deleteHighlight(highlightId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteHighlight(highlightId)
        }
    }

    /** Opens the highlight editor for text the reader just selected in the page. */
    fun onTextSelected(action: EpubSelectionAction, selection: EpubSelection) {
        val state = _uiState.value
        if (state.totalChapters <= 0) return
        _uiState.value = state.copy(
            highlightEditor = HighlightEditorState(
                highlightId = null,
                text = selection.text.trim(),
                locator = EpubTextLocator(state.chapterIndex, selection.start, selection.end),
                color = HighlightColor.YELLOW,
                note = "",
                focusNote = action == EpubSelectionAction.NOTE,
            ),
        )
    }

    /** Opens the editor for a saved highlight, from a tap on it in the page or in the notes sheet. */
    fun editHighlight(highlightId: Long) {
        val highlight = _uiState.value.highlights.firstOrNull { it.id == highlightId } ?: return
        _uiState.value = _uiState.value.copy(
            highlightEditor = HighlightEditorState(
                highlightId = highlight.id,
                text = highlight.selectedText,
                locator = null,
                color = HighlightColor.fromId(highlight.color),
                note = highlight.note,
                focusNote = false,
            ),
        )
    }

    fun updateHighlightEditor(color: HighlightColor? = null, note: String? = null) {
        val editor = _uiState.value.highlightEditor ?: return
        _uiState.value = _uiState.value.copy(
            highlightEditor = editor.copy(
                color = color ?: editor.color,
                note = note ?: editor.note,
            ),
        )
    }

    fun dismissHighlightEditor() {
        _uiState.value = _uiState.value.copy(highlightEditor = null)
    }

    fun saveHighlightEditor() {
        val state = _uiState.value
        val editor = state.highlightEditor ?: return
        val item = state.item ?: return
        _uiState.value = state.copy(highlightEditor = null)
        viewModelScope.launch {
            val existing = editor.highlightId?.let { id -> state.highlights.firstOrNull { it.id == id } }
            if (existing != null) {
                libraryRepository.updateHighlight(
                    existing.copy(color = editor.color.id, note = editor.note.trim()),
                )
            } else if (editor.locator != null) {
                libraryRepository.addHighlight(
                    HighlightEntity(
                        libraryItemId = item.id,
                        chapterIndex = editor.locator.chapterIndex,
                        selectedText = editor.text,
                        locator = editor.locator.encode(),
                        color = editor.color.id,
                        note = editor.note.trim(),
                    ),
                )
            }
        }
    }

    fun deleteHighlightFromEditor() {
        val id = _uiState.value.highlightEditor?.highlightId ?: return
        _uiState.value = _uiState.value.copy(highlightEditor = null)
        deleteHighlight(id)
    }

    fun jumpToHighlight(highlight: HighlightEntity) {
        val state = _uiState.value
        when {
            state.totalChapters > 0 -> goToChapter(
                requestedIndex = highlight.chapterIndex,
                // Older highlights only knew roughly where they were.
                scrollFraction = LEGACY_SCROLL.find(highlight.locator)
                    ?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0,
                scrollTarget = EpubScrollTarget.Highlight(highlight.id),
            )
            state.totalPages > 0 && highlight.pageNumber > 0 -> goToPdfPage(highlight.pageNumber)
        }
    }

    /** The book's highlights as Markdown, for sharing or saving. */
    fun highlightsMarkdown(): String {
        val state = _uiState.value
        val chapters = epubSession?.chapters
        return HighlightMarkdownExporter.export(
            title = state.item?.title.orEmpty(),
            author = state.item?.author,
            highlights = state.highlights,
            chapterLabel = { highlight ->
                when {
                    chapters != null -> {
                        val title = chapters.getOrNull(highlight.chapterIndex)?.title.orEmpty().trim()
                        val number = "Chapter ${highlight.chapterIndex + 1}"
                        if (title.isBlank() || title.equals(number, ignoreCase = true)) number else "$number: $title"
                    }
                    highlight.pageNumber > 0 -> "Page ${highlight.pageNumber}"
                    else -> "Highlights"
                }
            },
        )
    }

    fun highlightsExportFileName(): String =
        HighlightMarkdownExporter.fileName(_uiState.value.item?.title.orEmpty())

    /** Writes the Markdown export to a document the reader picked. Nothing leaves the device. */
    fun saveHighlightsExport(uri: Uri) {
        val markdown = highlightsMarkdown()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                        stream.write(markdown.toByteArray(Charsets.UTF_8))
                    } ?: error("no output stream")
                }.isSuccess
            }
            snackbarController.show(if (saved) "Highlights saved" else "Couldn't save highlights")
        }
    }

    fun openTocEntry(entry: EpubTocEntry) {
        if (_uiState.value.totalChapters <= 0 && _uiState.value.totalPages > 0) {
            goToPdfPage(entry.chapterIndex + 1)
            return
        }
        goToChapter(
            requestedIndex = entry.chapterIndex,
            scrollTarget = entry.fragment?.let(EpubScrollTarget::Anchor),
        )
    }

    /**
     * Searches the whole book as the reader types. Each keystroke cancels the
     * search before it, and the work runs off the main thread, so a large book
     * never blocks the page.
     */
    fun updateSearchQuery(query: String) {
        searchJob?.cancel()
        val tooShort = query.trim().length < BookSearch.MIN_QUERY_LENGTH
        _uiState.value = _uiState.value.copy(
            search = ReaderSearchState(query = query, isSearching = !tooShort),
        )
        val parsed = epubSession ?: return
        if (tooShort) return
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val result = withContext(Dispatchers.Default) {
                val chapters = searchableChapters ?: parsed.chapters
                    .mapIndexed { position, chapter ->
                        ensureActive()
                        SearchableChapter(position, chapter.html)
                    }
                    .also { searchableChapters = it }
                BookSearch.search(chapters, query, checkCancelled = { ensureActive() })
            }
            _uiState.value = _uiState.value.copy(
                search = ReaderSearchState(
                    query = query,
                    hits = result.hits,
                    truncated = result.truncated,
                    completed = true,
                ),
            )
        }
    }

    fun openSearchHit(hit: BookSearchHit) {
        goToChapter(
            requestedIndex = hit.chapterIndex,
            scrollTarget = EpubScrollTarget.TextMatch(_uiState.value.search.query, hit.ordinal),
        )
    }

    private fun goToChapter(
        requestedIndex: Int,
        scrollFraction: Double = 0.0,
        scrollTarget: EpubScrollTarget? = null,
    ) {
        val state = _uiState.value
        val parsed = epubSession ?: return
        val chapterIndex = ReaderNavigation.clampChapter(requestedIndex, parsed.chapters.size)
        if (chapterIndex == state.chapterIndex) {
            _uiState.value = state.copy(
                epubScrollFraction = scrollFraction.coerceIn(0.0, 1.0),
                epubScrollRequestId = state.epubScrollRequestId + 1L,
                epubScrollTarget = scrollTarget,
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
            epubScrollTarget = scrollTarget,
        )
        saveProgress()
    }

    private fun goToPdfPage(requestedPage: Int) {
        val path = _uiState.value.item?.localFilePath ?: return
        val page = PdfPaging.clampPage(requestedPage, _uiState.value.totalPages)
        if (page == (pdfPendingPage ?: _uiState.value.currentPage)) return
        // One render at a time, for the newest target. Concurrent renders
        // finished in any order, so the last to finish, not the last tapped,
        // decided the page.
        pdfPendingPage = page
        pdfRenderJob?.cancel()
        pdfRenderJob = viewModelScope.launch {
            renderPdfPage(path, page)
            if (pdfPendingPage == page) pdfPendingPage = null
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
        progressSaveJob?.cancel()
        saveProgress()
        viewModelScope.launch { libraryRepository.markOpened(itemId) }
        cleanupEpubResources()
    }

    override fun onCleared() {
        cleanupEpubResources()
        _uiState.value.item?.localFilePath?.let(pdfPageRenderer::release)
        super.onCleared()
    }

    private fun cleanupEpubResources() {
        epubSession = null
        _uiState.value.epubResourceDirectory?.let { directory ->
            runCatching { File(directory).deleteRecursively() }
        }
    }

    private companion object {
        const val EPUB_PARSE_TIMEOUT_MS = 30_000L
        const val MOBI_PARSE_TIMEOUT_MS = 30_000L
        const val PROGRESS_SAVE_DEBOUNCE_MS = 750L
        const val MAX_PDF_OUTLINE_BYTES = 16L * 1024L * 1024L
        val LEGACY_SCROLL = Regex("""scroll:([0-9.]+)""")
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}

/** A reader theme colour, stored as the CSS hex the WebView is given. */
private fun String.toColorInt(): Int = runCatching { android.graphics.Color.parseColor(this) }
    .getOrDefault(android.graphics.Color.BLACK)

internal fun unsupportedReaderFormatMessage(format: MediaFormat): String =
    "The reader does not support ${format.name} files yet. Choose an EPUB, AZW3, MOBI or PDF source."
