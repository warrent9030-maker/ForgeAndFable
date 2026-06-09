package com.forgeandfable.ui.screens.reader

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.epub.EpubParseResult
import com.forgeandfable.domain.epub.EpubParser
import com.forgeandfable.domain.epub.ReaderCssProvider
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.pdf.PdfPageRenderer
import com.forgeandfable.domain.pdf.PdfPaging
import com.forgeandfable.domain.reader.ReaderNavigation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
    val epubScrollFraction: Double = 0.0,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val pdfBitmap: Bitmap? = null,
    val isLoading: Boolean = true,
    val isAudio: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val userSettingsDao: UserSettingsDao,
    private val epubParser: EpubParser,
    private val readerCssProvider: ReaderCssProvider,
    private val pdfPageRenderer: PdfPageRenderer,
) : ViewModel() {

    private val itemId: Long = savedStateHandle.get<Long>("itemId") ?: 0L

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    init {
        loadItem()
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

            _uiState.value = _uiState.value.copy(
                item = item,
                progress = progress,
                isAudio = item.mediaType == MediaType.AUDIOBOOK,
            )

            when {
                // EPUB — parse and load first chapter
                item.format == MediaFormat.EPUB -> loadEpub(item, progress)
                // PDF — prepare page count
                item.format == MediaFormat.PDF -> loadPdf(item, progress)
                // Audio — no reader, just metadata
                item.mediaType == MediaType.AUDIOBOOK -> _uiState.value =
                    _uiState.value.copy(isLoading = false)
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
        when (val parsed = epubParser.parse(path)) {
            is EpubParseResult.Error -> {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = parsed.message,
                )
            }
            is EpubParseResult.Success -> {
                val settings = userSettingsDao.get() ?: UserSettingsEntity()
                val chapterIndex = ReaderNavigation.clampChapter(
                    progress?.chapterIndex ?: 0,
                    parsed.chapters.size,
                )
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
                    currentPage = 0,
                    totalPages = 0,
                    pdfBitmap = null,
                    isLoading = false,
                    error = null,
                )
                saveProgress()
            }
        }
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
        )
    }

    private suspend fun renderPdfPage(
        path: String,
        requestedPage: Int,
        initial: Boolean = false,
    ) {
        runCatching {
            pdfPageRenderer.renderPage(path, requestedPage)
        }.fold(
            onSuccess = { page ->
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
        _uiState.value = _uiState.value.copy(
            epubScrollFraction = fraction.coerceIn(0.0, 1.0),
        )
    }

    private fun goToChapter(requestedIndex: Int) {
        val state = _uiState.value
        val itemPath = state.item?.localFilePath ?: return
        viewModelScope.launch {
            val parsed = epubParser.parse(itemPath)
            if (parsed !is EpubParseResult.Success) return@launch
            val chapterIndex = ReaderNavigation.clampChapter(requestedIndex, parsed.chapters.size)
            val chapter = parsed.chapters[chapterIndex]
            _uiState.value = _uiState.value.copy(
                chapterIndex = chapterIndex,
                totalChapters = parsed.chapters.size,
                chapterTitle = chapter.title,
                chapterContent = chapter.html,
                epubBaseUrl = parsed.resourceBaseUrl,
                epubResourceDirectory = parsed.resourceDirectory,
                epubScrollFraction = 0.0,
            )
            saveProgress()
        }
    }

    private fun goToPdfPage(requestedPage: Int) {
        val path = _uiState.value.item?.localFilePath ?: return
        val page = PdfPaging.clampPage(requestedPage, _uiState.value.totalPages)
        if (page == _uiState.value.currentPage) return
        viewModelScope.launch {
            renderPdfPage(path, page)
        }
    }

    private fun saveProgress() {
        viewModelScope.launch {
            val state = _uiState.value
            state.item ?: return@launch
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
    }

    fun close() {
        saveProgress()
        cleanupEpubResources()
    }

    override fun onCleared() {
        cleanupEpubResources()
        super.onCleared()
    }

    private fun cleanupEpubResources() {
        _uiState.value.epubResourceDirectory?.let { directory ->
            runCatching { File(directory).deleteRecursively() }
        }
    }
}
