package com.forgeandfable.ui.screens.reader

import androidx.compose.runtime.rememberUpdatedState
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.forgeandfable.ui.components.BookmarkSheet
import com.forgeandfable.ui.components.ForgeCircleIconButton
import com.forgeandfable.ui.components.EpubPageHandle
import com.forgeandfable.ui.components.EpubWebView
import com.forgeandfable.ui.components.ForgeErrorState
import com.forgeandfable.ui.components.PdfPageView
import com.forgeandfable.ui.components.epubHighlightsJson
import com.forgeandfable.ui.components.epubSpeakingJson
import com.forgeandfable.domain.epub.ReaderFontSize
import com.forgeandfable.domain.epub.ReaderTheme
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.WhiteOverlay10

/**
 * The reader page colours live on [ReaderTheme] as CSS hex so the WebView and
 * the native chrome around it cannot drift apart. Parsed here rather than held
 * as Compose colours because the domain layer stays framework-agnostic.
 */
private fun String.toReaderColor(): Color = Color(("FF" + removePrefix("#")).toLong(16))

private val ReaderTheme.pageColor: Color get() = backgroundColor.toReaderColor()
private val ReaderTheme.inkColor: Color get() = textColor.toReaderColor()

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
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val readAloud by viewModel.readAloud.collectAsStateWithLifecycle()
    val isReadingAloud = readAloud.itemId != null && readAloud.itemId == uiState.item?.id
    val pageHandle = remember { EpubPageHandle() }
    var showBookmarks by remember { mutableStateOf(false) }
    var showPageStyle by remember { mutableStateOf(false) }
    var showContents by remember { mutableStateOf(false) }
    var showPageJump by remember { mutableStateOf(false) }
    var contentsTab by rememberSaveable { mutableIntStateOf(0) }
    // Tapping the page hides the reader's chrome and the system bars; tapping again brings them back.
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    ImmersiveSystemBars(hidden = !controlsVisible)
    val isEpub = uiState.totalChapters > 0
    val isPdf = uiState.totalPages > 0 && uiState.chapterContent.isBlank()
    // One screen at a time on a scrolled chapter, crossing into the next or
    // previous chapter at its edge; one page on a PDF (idea-2026-10-29-1).
    val turnPage: (Boolean) -> Unit = { forward ->
        when {
            isEpub -> pageHandle.turn(forward) {
                if (forward) viewModel.nextChapterFromEnd() else viewModel.previousChapterAtEnd()
            }
            isPdf -> if (forward) viewModel.nextPage() else viewModel.previousPage()
        }
    }
    val onPageTap: (Double) -> Unit = { x ->
        when (ReaderPageTurns.tapAction(x, uiState.tapToTurn, rtl = uiState.epubIsRtl)) {
            ReaderTapAction.BACK -> turnPage(false)
            ReaderTapAction.FORWARD -> turnPage(true)
            ReaderTapAction.TOGGLE_CHROME -> controlsVisible = !controlsVisible
        }
    }
    val currentTurnPage by rememberUpdatedState(turnPage)
    DisposableEffect(viewModel) {
        val handler = object : ReaderVolumeKeys.Handler {
            override fun active() = viewModel.volumeKeysTurnPages()
            override fun turn(forward: Boolean) = currentTurnPage(forward)
        }
        ReaderVolumeKeys.handler = handler
        onDispose { if (ReaderVolumeKeys.handler === handler) ReaderVolumeKeys.handler = null }
    }
    val context = LocalContext.current
    val saveHighlightsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri -> if (uri != null) viewModel.saveHighlightsExport(uri) }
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

    val pageColor = uiState.readerTheme.pageColor
    val inkColor = uiState.readerTheme.inkColor
    // Loading, error and other non-page states sit on the themed page, so they
    // take their colours from the theme too — the app palette assumes the dark
    // app background and washes out on a light page.
    val accentColor = uiState.readerTheme.accentColor.toReaderColor()
    val secondaryInkColor = inkColor.copy(alpha = 0.9f)

    if (uiState.isLoading) {
        Box(
            modifier = Modifier.fillMaxSize().background(pageColor),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = accentColor)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = uiState.item?.title?.let { "Opening $it…" } ?: "Opening book…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryInkColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }
        }
        return
    }

    if (uiState.error != null) {
        Box(
            modifier = Modifier.fillMaxSize().background(pageColor),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ForgeErrorState(
                    message = uiState.error.orEmpty(),
                    onRetry = viewModel::retry.takeIf { uiState.errorRetryable },
                    accentColor = accentColor,
                    contentColor = inkColor,
                    secondaryContentColor = secondaryInkColor,
                )
                // Back returns to wherever the reader was opened from (usually the book page).
                TextButton(
                    onClick = navigateBack,
                    colors = ButtonDefaults.textButtonColors(contentColor = inkColor),
                ) {
                    Text("Go back")
                }
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(pageColor)) {

        // ── Reading Surface ─────────────────────────────────────
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // ── Top Chrome ──────────────────────────────────────
            // Back and bookmark as the shared circular buttons, with the
            // chapter centred between them. The font controls and the progress
            // bar that used to stack under this row now live in the single
            // floating pill at the foot of the screen.
            if (controlsVisible) Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ForgeCircleIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = navigateBack,
                    tint = inkColor,
                    background = inkColor.copy(alpha = 0.08f),
                )
                Text(
                    text = readerTitleLine(uiState.chapterTitle.ifBlank { uiState.item?.title.orEmpty() }),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                    color = inkColor.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
                if (uiState.totalChapters > 0 && !isReadingAloud) {
                    ForgeCircleIconButton(
                        icon = Icons.Filled.Headphones,
                        contentDescription = "Read aloud",
                        onClick = {
                            pageHandle.firstVisibleTextOffset { offset -> viewModel.startReadAloud(offset) }
                        },
                        tint = inkColor,
                        background = inkColor.copy(alpha = 0.08f),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (uiState.toc.isNotEmpty()) {
                    ForgeCircleIconButton(
                        icon = Icons.AutoMirrored.Filled.Toc,
                        contentDescription = "Contents and search",
                        onClick = { showContents = true },
                        tint = inkColor,
                        background = inkColor.copy(alpha = 0.08f),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                ForgeCircleIconButton(
                    icon = Icons.Filled.BookmarkAdd,
                    contentDescription = "Bookmark this position",
                    onClick = { viewModel.addBookmark() },
                    tint = inkColor,
                    background = inkColor.copy(alpha = 0.08f),
                )
            }

            // ── Content Area ────────────────────────────────────
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(pageColor)
                    .then(if (controlsVisible) Modifier else Modifier.statusBarsPadding())
                    .padding(horizontal = 12.dp, vertical = 16.dp),
            ) {
                val resourceDirectory = uiState.epubResourceDirectory
                if (uiState.chapterContent.isNotBlank() && resourceDirectory != null) {
                    val highlightsJson = remember(uiState.highlights, uiState.chapterIndex) {
                        epubHighlightsJson(uiState.highlights, uiState.chapterIndex)
                    }
                    EpubWebView(
                        html = uiState.chapterContent,
                        css = uiState.epubCss,
                        resourceDirectory = resourceDirectory,
                        chapterHref = uiState.epubChapterHref,
                        initialScrollFraction = uiState.epubScrollFraction,
                        scrollRequestId = uiState.epubScrollRequestId,
                        onScrollFractionChanged = viewModel::updateEpubScrollFraction,
                        modifier = Modifier.fillMaxSize(),
                        highlightsJson = highlightsJson,
                        scrollTarget = uiState.epubScrollTarget,
                        onSelectionAction = viewModel::onTextSelected,
                        onHighlightTapped = viewModel::editHighlight,
                        onPageTapped = onPageTap,
                        speakingJson = readAloud
                            .takeIf { isReadingAloud && it.chapterIndex == uiState.chapterIndex && it.sentenceStart >= 0 }
                            ?.let { epubSpeakingJson(it.sentenceStart, it.sentenceEnd, it.sentenceText) },
                        pageHandle = pageHandle,
                    )
                } else if (uiState.totalPages > 0) {
                    val bitmap = uiState.pdfBitmap
                    if (bitmap != null) {
                        PdfPageView(
                            bitmap = bitmap,
                            modifier = Modifier.fillMaxSize(),
                            onTap = onPageTap,
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Rendering page...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = secondaryInkColor,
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
                            color = inkColor,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            uiState.item?.author ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryInkColor,
                        )
                        Spacer(Modifier.height(24.dp))
                        Text(
                            "Use the mini-player to control playback",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryInkColor,
                        )
                    }
                }
            }

            if (isReadingAloud && controlsVisible) {
                ReadAloudBar(
                    state = readAloud,
                    onPrevious = viewModel::previousSentence,
                    onPlayPause = viewModel::toggleReadAloud,
                    onNext = viewModel::nextSentence,
                    onCycleRate = viewModel::cycleReadAloudRate,
                    onSleepTimer = viewModel::setReadAloudSleepTimer,
                    onStop = viewModel::stopReadAloud,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            // ── Floating reader controls ────────────────────────
            if ((isEpub || isPdf) && controlsVisible) {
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
                    // A PDF has no chapters to scroll: give it a page slider and a
                    // page number instead, and let the label open the jump field.
                    pageSeek = if (isPdf && uiState.totalPages > 1) {
                        PageSeek(
                            page = uiState.currentPage,
                            totalPages = uiState.totalPages,
                            onSeek = viewModel::goToPage,
                            onOpenJump = { showPageJump = true },
                        )
                    } else {
                        null
                    },
                    fontSize = uiState.fontSize,
                    pageColor = pageColor,
                    onPrevious = viewModel::previousPage,
                    onNext = viewModel::nextPage,
                    onSmallerFont = { viewModel.adjustFontSize(-1) },
                    onLargerFont = { viewModel.adjustFontSize(1) },
                    onOpenPageStyle = { showPageStyle = true },
                    onOpenNotes = { showBookmarks = true },
                )
            }
        }
    }


    if (showContents) {
        ReaderContentsSheet(
            toc = uiState.toc,
            // A PDF's contents entry is a page index, so the open page marks it.
            currentChapter = if (isPdf) uiState.currentPage - 1 else uiState.chapterIndex,
            showSearch = uiState.totalChapters > 0,
            chapterTitles = uiState.chapterTitles,
            search = uiState.search,
            tab = contentsTab,
            onTabChange = { contentsTab = it },
            onOpenEntry = { entry ->
                viewModel.openTocEntry(entry)
                showContents = false
            },
            onQueryChange = viewModel::updateSearchQuery,
            onOpenHit = { hit ->
                viewModel.openSearchHit(hit)
                showContents = false
            },
            onDismiss = { showContents = false },
        )
    }

    if (showPageJump && uiState.totalPages > 0) {
        PdfPageJumpDialog(
            currentPage = uiState.currentPage,
            totalPages = uiState.totalPages,
            onGo = { page ->
                viewModel.goToPage(page)
                showPageJump = false
            },
            onDismiss = { showPageJump = false },
        )
    }

    if (showPageStyle) {
        ReaderPageStyleSheet(
            theme = uiState.readerTheme,
            margin = uiState.readerMargin,
            lineSpacing = uiState.readerLineSpacing,
            fontFamily = uiState.fontFamily,
            onTheme = viewModel::setReaderTheme,
            onMargin = viewModel::setReaderMargin,
            onLineSpacing = viewModel::setReaderLineSpacing,
            onFontFamily = viewModel::setFontFamily,
            showFontFamily = uiState.chapterContent.isNotBlank(),
            tapToTurn = uiState.tapToTurn,
            volumeKeysTurn = uiState.volumeKeysTurn,
            onTapToTurn = viewModel::setTapToTurn,
            onVolumeKeysTurn = viewModel::setVolumeKeysTurn,
            onDismiss = { showPageStyle = false },
        )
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
            onDeleteHighlight = viewModel::deleteHighlight,
            manualHighlightEntry = uiState.totalChapters <= 0,
            onJumpToHighlight = { highlight ->
                viewModel.jumpToHighlight(highlight)
                showBookmarks = false
            },
            onEditHighlight = { highlight -> viewModel.editHighlight(highlight.id) },
            onShareHighlights = {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, viewModel.highlightsExportFileName().removeSuffix(".md"))
                    putExtra(Intent.EXTRA_TEXT, viewModel.highlightsMarkdown())
                }
                context.startActivity(Intent.createChooser(share, "Share highlights"))
            },
            onSaveHighlights = { saveHighlightsLauncher.launch(viewModel.highlightsExportFileName()) },
        )
    }

    uiState.highlightEditor?.let { editor ->
        HighlightEditorSheet(
            editor = editor,
            onColor = { viewModel.updateHighlightEditor(color = it) },
            onNote = { viewModel.updateHighlightEditor(note = it) },
            onSave = viewModel::saveHighlightEditor,
            onDelete = viewModel::deleteHighlightFromEditor,
            onDismiss = viewModel::dismissHighlightEditor,
        )
    }
}

/**
 * One-line form of a chapter title. EPUB headings often break the line
 * ("CHAPTER II.<br/>The Pool of Tears"), and a one-line label would otherwise
 * stop at the break.
 */
internal fun readerTitleLine(title: String): String =
    title.lines().map(String::trim).filter(String::isNotEmpty).joinToString(" · ")
        .replace(Regex("\\s+"), " ")

/** Hides the status and navigation bars while [hidden]; a swipe from the edge shows them briefly. */
@Composable
private fun ImmersiveSystemBars(hidden: Boolean) {
    val view = LocalView.current
    DisposableEffect(hidden) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hidden) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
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
    pageSeek: PageSeek?,
    fontSize: Int,
    pageColor: Color,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSmallerFont: () -> Unit,
    onLargerFont: () -> Unit,
    onOpenPageStyle: () -> Unit,
    onOpenNotes: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Fades into the page, not the app background, so the pill does not
            // sit on a dark wash when the page is light. The pill itself keeps
            // its dark surface: it reads as a toolbar over the page.
            .background(Brush.verticalGradient(listOf(Color.Transparent, pageColor)))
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
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .then(
                            if (pageSeek == null) {
                                Modifier
                            } else {
                                Modifier.clickable(
                                    onClickLabel = "Go to a page",
                                    onClick = pageSeek.onOpenJump,
                                )
                            },
                        ),
                )
                Text(
                    text = progressLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                )
            }

            if (pageSeek == null) {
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
            } else {
                PagePositionSlider(pageSeek)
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
                ReaderControlButton(
                    icon = Icons.Filled.TextFormat,
                    contentDescription = "Page style",
                    enabled = true,
                    onClick = onOpenPageStyle,
                )
                if (showFontControls) {
                    ReaderControlButton(
                        icon = Icons.Filled.Remove,
                        contentDescription = "Smaller text",
                        enabled = fontSize > ReaderFontSize.MIN,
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
                        enabled = fontSize < ReaderFontSize.MAX,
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

/** The page slider and the "go to page" field a PDF offers instead of a chapter list. */
internal data class PageSeek(
    val page: Int,
    val totalPages: Int,
    val onSeek: (Int) -> Unit,
    val onOpenJump: () -> Unit,
)

/**
 * Drags through a PDF's pages. The slider holds its own value while the thumb
 * moves and asks for the page once, on release, so dragging does not queue a
 * render for every pixel.
 */
@Composable
private fun PagePositionSlider(seek: PageSeek) {
    var dragging by remember { mutableFloatStateOf(seek.page.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    val position = if (isDragging) dragging else seek.page.toFloat()
    Slider(
        value = position,
        onValueChange = {
            dragging = it
            isDragging = true
        },
        onValueChangeFinished = {
            isDragging = false
            seek.onSeek(dragging.roundToInt())
        },
        valueRange = 1f..seek.totalPages.toFloat(),
        colors = SliderDefaults.colors(
            thumbColor = Primary,
            activeTrackColor = Primary,
            inactiveTrackColor = WhiteOverlay10,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Page" },
    )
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
