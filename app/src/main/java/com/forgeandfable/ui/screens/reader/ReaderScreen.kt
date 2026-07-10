package com.forgeandfable.ui.screens.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.ui.components.BookmarkSheet
import com.forgeandfable.ui.components.EpubWebView
import com.forgeandfable.ui.components.PdfPageView
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceDim

/**
 * EPUB / PDF reader screen.
 *
 * EPUB: renders HTML chapter content via AndroidView + WebView.
 * PDF: renders pages via AndroidView + PdfRenderer or a custom canvas.
 * Both live in the "reader" surface with a unified chrome (progress bar, nav).
 */
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    var showBookmarks by remember { mutableStateOf(false) }
    val readerProgress = when {
        uiState.totalChapters > 0 -> {
            ((uiState.chapterIndex + uiState.epubScrollFraction).toFloat() / uiState.totalChapters)
                .coerceIn(0f, 1f)
        }
        uiState.totalPages > 0 -> {
            (uiState.currentPage.toFloat() / uiState.totalPages).coerceIn(0f, 1f)
        }
        else -> 0f
    }

    if (uiState.isLoading) {
        Box(
            modifier = Modifier.fillMaxSize().background(Background),
            contentAlignment = Alignment.Center,
        ) {
            Text("Loading…", color = OnSurfaceVariant)
        }
        return
    }

    if (uiState.error != null) {
        Box(
            modifier = Modifier.fillMaxSize().background(Background),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("⚠️", fontSize = 40.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    uiState.error.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "← Go Back",
                    style = MaterialTheme.typography.labelLarge,
                    color = Primary,
                    modifier = Modifier.clickable { onNavigateBack() },
                )
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {

        // ── Reading Surface ─────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            val midX = size.width / 2f
                            if (offset.x < midX) {
                                viewModel.previousPage()
                            } else {
                                viewModel.nextPage()
                            }
                        },
                    )
                },
        ) {
            // ── Top Chrome ──────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(SurfaceDim.copy(alpha = 0.85f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "←",
                    fontSize = 20.sp,
                    color = Primary,
                    modifier = Modifier.clickable {
                        viewModel.close()
                        onNavigateBack()
                    },
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        uiState.item?.title ?: "",
                        style = MaterialTheme.typography.labelLarge,
                        color = OnSurface,
                        maxLines = 1,
                    )
                    Text(
                        uiState.chapterTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (uiState.chapterContent.isNotBlank()) {
                    Text(
                        "A−",
                        style = MaterialTheme.typography.labelLarge,
                        color = Primary,
                        modifier = Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                            .clickable { viewModel.adjustFontSize(-1) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                    Text(
                        "A+",
                        style = MaterialTheme.typography.labelLarge,
                        color = Primary,
                        modifier = Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                            .clickable { viewModel.adjustFontSize(1) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                Text(
                    "Bookmark",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .clickable { viewModel.addBookmark() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Text(
                    "Notes",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .clickable { showBookmarks = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }

            // ── Progress bar ────────────────────────────────────
            LinearProgressIndicator(
                progress = { readerProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = PrimaryContainer,
                trackColor = SurfaceContainerHighest,
            )

            // ── Content Area ────────────────────────────────────
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Background)
                    .padding(horizontal = 12.dp, vertical = 16.dp),
            ) {
                if (uiState.chapterContent.isNotBlank()) {
                    EpubWebView(
                        html = uiState.chapterContent,
                        css = uiState.epubCss,
                        resourceDirectory = requireNotNull(uiState.epubResourceDirectory),
                        chapterHref = uiState.epubChapterHref,
                        onScrollFractionChanged = viewModel::updateEpubScrollFraction,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (uiState.totalPages > 0) {
                    val bitmap = uiState.pdfBitmap
                    if (bitmap != null) {
                        PdfPageView(
                            bitmap = bitmap,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Rendering page...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = OnSurfaceVariant,
                            )
                        }
                    }
                } else if (uiState.isAudio) {
                    // Audiobook listener UI
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    ) {
                        Text("🎧", fontSize = 64.sp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            uiState.item?.title ?: "",
                            style = MaterialTheme.typography.headlineSmall,
                            color = OnSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            uiState.item?.author ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                        Text(
                            "Use the mini-player to control playback",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                }
            }

            // ── Bottom Chrome (page counter) ────────────────────
            if (uiState.totalPages > 0 && uiState.chapterContent.isBlank()) {
                Text(
                    text = "${uiState.currentPage} / ${uiState.totalPages}",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                )
            } else if (uiState.totalChapters > 0) {
                Text(
                    text = "Chapter ${uiState.chapterIndex + 1} / ${uiState.totalChapters}",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                )
            }
        }

        // ── Page-turn affordances ───────────────────────────────
        // Subtle chevrons hinting that the left/right edges flip pages.
        val isPaged = uiState.chapterContent.isNotBlank() || uiState.totalPages > 0
        if (isPaged) {
            Text(
                "‹",
                fontSize = 28.sp,
                color = OnSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 4.dp),
            )
            Text(
                "›",
                fontSize = 28.sp,
                color = OnSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp),
            )
        }
    }

    if (showBookmarks) {
        BookmarkSheet(
            bookmarks = uiState.bookmarks,
            highlights = uiState.highlights,
            allowHighlights = uiState.totalChapters > 0 || uiState.totalPages > 0,
            onDismiss = { showBookmarks = false },
            onAddBookmark = viewModel::addBookmark,
            onJumpToBookmark = { bookmark ->
                viewModel.jumpToBookmark(bookmark)
                showBookmarks = false
            },
            onSaveBookmarkNote = viewModel::updateBookmarkNote,
            onDeleteBookmark = viewModel::deleteBookmark,
            onAddHighlight = viewModel::addHighlight,
            onSaveHighlightNote = viewModel::updateHighlightNote,
            onDeleteHighlight = viewModel::deleteHighlight,
        )
    }
}
