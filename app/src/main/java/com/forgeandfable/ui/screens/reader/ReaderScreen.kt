package com.forgeandfable.ui.screens.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import com.forgeandfable.ui.components.BookmarkSheet
import com.forgeandfable.ui.components.ForgeCircleIconButton
import com.forgeandfable.ui.components.EpubWebView
import com.forgeandfable.ui.components.ForgeErrorState
import com.forgeandfable.ui.components.PdfPageView
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.WhiteOverlay10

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
    onUnlock: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalContext.current.readerActivity()
    DisposableEffect(lifecycleOwner, viewModel, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onReaderResumed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            // A backgrounded entry stays composed. Configuration replacement
            // disposes it but retains its ViewModel and lease. Navigation away
            // really ends the reader even when its back-stack entry is retained.
            if (activity?.isChangingConfigurations != true) viewModel.close()
        }
    }
    var showBookmarks by remember { mutableStateOf(false) }
    val navigateBack = {
        viewModel.close()
        onNavigateBack()
    }
    BackHandler(onBack = navigateBack)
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
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Primary)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = uiState.item?.title?.let { "Opening $it…" } ?: "Opening book…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }
        }
        return
    }

    if (uiState.accessDenied) {
        Box(
            modifier = Modifier.fillMaxSize().background(Background).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Unlock reading",
                    style = MaterialTheme.typography.headlineSmall,
                    color = OnSurface,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Start your free trial or unlock lifetime access to open this book. Your books and progress are safe.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = onUnlock) { Text("View access options") }
                TextButton(onClick = viewModel::retry) { Text("Try again") }
                TextButton(onClick = navigateBack) { Text("Back to library") }
            }
        }
        return
    }

    if (uiState.error != null) {
        Box(
            modifier = Modifier.fillMaxSize().background(Background),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ForgeErrorState(
                    message = uiState.error.orEmpty(),
                    onRetry = viewModel::retry,
                )
                TextButton(onClick = navigateBack) {
                    Text("Back to library")
                }
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {

        // ── Reading Surface ─────────────────────────────────────
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // ── Top Chrome ──────────────────────────────────────
            // Back and bookmark as the shared circular buttons, with the
            // chapter centred between them. The font controls and the progress
            // bar that used to stack under this row now live in the single
            // floating pill at the foot of the screen.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ForgeCircleIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to library",
                    onClick = navigateBack,
                )
                Text(
                    text = uiState.chapterTitle.ifBlank { uiState.item?.title.orEmpty() },
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                    color = OnSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
                ForgeCircleIconButton(
                    icon = Icons.Filled.BookmarkAdd,
                    contentDescription = "Bookmark this position",
                    onClick = { viewModel.addBookmark() },
                )
            }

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
                        initialScrollFraction = uiState.epubScrollFraction,
                        scrollRequestId = uiState.epubScrollRequestId,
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

            // ── Floating reader controls ────────────────────────
            val isEpub = uiState.totalChapters > 0
            val isPdf = uiState.totalPages > 0 && uiState.chapterContent.isBlank()
            if (isEpub || isPdf) {
                val canGoBack = if (isEpub) uiState.chapterIndex > 0 else uiState.currentPage > 1
                val canGoForward = if (isEpub) {
                    uiState.chapterIndex < uiState.totalChapters - 1
                } else {
                    uiState.currentPage < uiState.totalPages
                }
                ReaderControlPill(
                    positionLabel = if (isEpub) {
                        "Chapter ${uiState.chapterIndex + 1} of ${uiState.totalChapters}"
                    } else {
                        "Page ${uiState.currentPage} of ${uiState.totalPages}"
                    },
                    progressLabel = "${(readerProgress * 100).toInt()}% read",
                    progress = readerProgress,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    showFontControls = uiState.chapterContent.isNotBlank(),
                    fontSize = uiState.fontSize,
                    onPrevious = viewModel::previousPage,
                    onNext = viewModel::nextPage,
                    onSmallerFont = { viewModel.adjustFontSize(-1) },
                    onLargerFont = { viewModel.adjustFontSize(1) },
                    onOpenNotes = { showBookmarks = true },
                )
            }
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

/**
 * The reader's controls as one floating pill, replacing the three stacked bars
 * (font row, progress bar, prev/next row) this screen used to carry.
 *
 * It sits in the layout rather than over the text: the EPUB WebView scrolls its
 * own content, so an overlay would permanently hide the last lines of every
 * chapter. The mockup's auto-hiding chrome is a behaviour change and is not
 * part of this pass.
 */
@Composable
private fun ReaderControlPill(
    positionLabel: String,
    progressLabel: String,
    progress: Float,
    canGoBack: Boolean,
    canGoForward: Boolean,
    showFontControls: Boolean,
    fontSize: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSmallerFont: () -> Unit,
    onLargerFont: () -> Unit,
    onOpenNotes: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Background)))
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 14.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(SurfaceContainer.copy(alpha = 0.94f))
                .border(1.dp, WhiteOverlay10, RoundedCornerShape(26.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = positionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = progressLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(9.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(WhiteOverlay10),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brush.horizontalGradient(listOf(PrimaryContainer, PrimaryFixed))),
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReaderControlButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Previous",
                    enabled = canGoBack,
                    onClick = onPrevious,
                )
                if (showFontControls) {
                    ReaderControlButton(
                        icon = Icons.Filled.Remove,
                        contentDescription = "Smaller text",
                        enabled = true,
                        onClick = onSmallerFont,
                    )
                    Text(
                        text = "$fontSize pt",
                        style = MaterialTheme.typography.labelMedium,
                        color = OnSurfaceVariant,
                        maxLines = 1,
                    )
                    ReaderControlButton(
                        icon = Icons.Filled.Add,
                        contentDescription = "Larger text",
                        enabled = true,
                        onClick = onLargerFont,
                    )
                }
                ReaderControlButton(
                    icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                    contentDescription = "Bookmarks and notes",
                    enabled = true,
                    onClick = onOpenNotes,
                )
                ReaderControlButton(
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Next",
                    enabled = canGoForward,
                    onClick = onNext,
                )
            }
        }
    }
}

@Composable
private fun ReaderControlButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                enabled = enabled,
                onClickLabel = contentDescription,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) OnSurfaceVariant else OnSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.size(21.dp),
        )
    }
}


private tailrec fun Context.readerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.readerActivity()
    else -> null
}
