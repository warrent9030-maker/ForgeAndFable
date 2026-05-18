package com.forgeandfable.ui.screens.reader

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ReaderUiState(
    val item: LibraryItemEntity? = null,
    val progress: ProgressEntity? = null,
    val chapterIndex: Int = 0,
    val totalChapters: Int = 0,
    val chapterTitle: String = "Loading…",
    val chapterContent: String = "",     // HTML or plain text per chapter
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val isLoading: Boolean = true,
    val isAudio: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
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
                isAudio = item.mediaType.name == "AUDIOBOOK",
            )

            when {
                // EPUB — parse and load first chapter
                item.format.name == "EPUB" -> loadEpub(item)
                // PDF — prepare page count
                item.format.name == "PDF" -> loadPdf(item)
                // Audio — no reader, just metadata
                item.mediaType.name == "AUDIOBOOK" -> _uiState.value =
                    _uiState.value.copy(isLoading = false)
            }
        }
    }

    private suspend fun loadEpub(item: LibraryItemEntity) {
        // In production: use epublib or similar to parse the EPUB file
        // and extract chapters as HTML strings.
        val path = item.localFilePath
        if (path == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "EPUB file is not downloaded yet",
            )
            return
        }
        try {
            // val epubBook = EpubReader().read(FileInputStream(path))
            // val chapters = epubBook.contents.map { it.reader }
            // Placeholder:
            _uiState.value = _uiState.value.copy(
                chapterTitle = item.title,
                chapterContent = "<h2>${item.title}</h2><p>By ${item.author}</p><p>EPUB rendering is not implemented yet. This pass keeps reader support tracked as a follow-up instead of showing incomplete book content.</p>",
                totalChapters = 1,
                totalPages = 1,
                isLoading = false,
            )
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "Failed to load EPUB: ${e.message}",
            )
        }
    }

    private suspend fun loadPdf(item: LibraryItemEntity) {
        val path = item.localFilePath
        if (path == null) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "PDF file is not downloaded yet",
            )
            return
        }
        try {
            // val file = File(path)
            // val parcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            // val renderer = PdfRenderer(parcelFileDescriptor)
            // val pageCount = renderer.pageCount
            // Placeholder:
            _uiState.value = _uiState.value.copy(
                chapterTitle = item.title,
                totalPages = item.pageCount,
                currentPage = 1,
                isLoading = false,
            )
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "Failed to load PDF: ${e.message}",
            )
        }
    }

    fun nextPage() {
        _uiState.value = _uiState.value.copy(
            currentPage = (_uiState.value.currentPage + 1).coerceAtMost(_uiState.value.totalPages),
        )
        saveProgress()
    }

    fun previousPage() {
        _uiState.value = _uiState.value.copy(
            currentPage = (_uiState.value.currentPage - 1).coerceAtLeast(0),
        )
        saveProgress()
    }

    private fun saveProgress() {
        viewModelScope.launch {
            _uiState.value.item ?: return@launch
            val fraction = if (_uiState.value.totalPages > 0) {
                _uiState.value.currentPage.toDouble() / _uiState.value.totalPages
            } else 0.0
            libraryRepository.saveProgress(itemId, fraction)
        }
    }

    fun close() {
        saveProgress()
    }
}
