package com.forgeandfable.ui.screens.player

import androidx.compose.material3.ExperimentalMaterial3Api
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import kotlin.math.roundToInt
import com.forgeandfable.domain.player.EqualizerPreset
import com.forgeandfable.domain.player.EqualizerSetting
import com.forgeandfable.domain.player.EqualizerCurves
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GraphicEq
import com.forgeandfable.domain.player.showsPauseButton
import com.forgeandfable.domain.player.statusMessage
import com.forgeandfable.domain.player.PlaybackPhase
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.domain.player.ChapterScrubber
import com.forgeandfable.domain.player.PlaybackState
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.player.PlayerChapter
import com.forgeandfable.domain.player.ScrubberSegment
import com.forgeandfable.domain.player.UpNextCountdown
import com.forgeandfable.domain.player.SleepTimerPreset
import com.forgeandfable.domain.player.VolumeBoost
import com.forgeandfable.ui.components.BookmarkSheet
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.OutlineVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.WhiteOverlay10
import com.forgeandfable.ui.theme.WhiteOverlay5
import kotlin.math.cos
import kotlin.math.sin

/**
 * Now playing.
 *
 * Restyle notes (feature/ui-restyle-2026): the ring around the cover carries
 * whole-book progress, and the old linear slider is replaced by a
 * chapter-segmented scrubber — one block per real chapter, the current one
 * swollen and filled. Playback behaviour is unchanged: dragging the current
 * block scrubs within the chapter exactly as the slider did, and tapping
 * another block is the same seek the chapter sheet performs.
 */
internal val NextUpSlotHeight = 48.dp
internal const val NextUpSlotTag = "next-up-slot"

/**
 * The row under the scrubber: "Next: <title>" while a book plays, then the
 * Up-next countdown with Cancel / Play now once it ends. Both share one fixed
 * height, so the seek bar and transport controls stay where the user's thumb
 * already is when the countdown starts (lens ux-2026-10-29-3).
 */
@Composable
internal fun NextUpSlot(
    nextUp: NextUpPreview?,
    upNext: UpNextCountdown?,
    onClearPick: () -> Unit,
    onCancelUpNext: () -> Unit,
    onPlayUpNextNow: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(NextUpSlotHeight)
            .testTag(NextUpSlotTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = when {
            upNext != null -> "Up next in ${upNext.secondsLeft}s: ${upNext.title}"
            nextUp != null -> "Next: ${nextUp.title}"
            else -> return@Row
        }
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .semantics { if (upNext != null) liveRegion = LiveRegionMode.Polite },
        )
        if (upNext != null) {
            // Icons, so the title keeps the width: with "Cancel" and "Play now"
            // spelled out it was cut to "Up next in 4s: Ali…" at large text
            // (lens ux-2026-10-30-3). Each stays a 48dp target with a spoken label.
            IconButton(onClick = onCancelUpNext) {
                Icon(Icons.Filled.Close, contentDescription = "Cancel Up next", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onPlayUpNextNow) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Play ${upNext.title} now", tint = Primary)
            }
        } else if (nextUp?.isPick == true) {
            // "Clear, button" alone didn't say what it clears (lens ux-2026-10-29-5).
            TextButton(
                onClick = onClearPick,
                modifier = Modifier.semantics { contentDescription = "Clear Play next: ${nextUp.title}" },
            ) { Text("Clear", maxLines = 1) }
        }
    }
}

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onNavigateBack: () -> Unit,
    onOpenBook: (Long) -> Unit = {},
) {
    val state by viewModel.playbackState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val nextUp by viewModel.nextUp.collectAsStateWithLifecycle()
    val pageScroll = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var showBookmarks by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.bookmarkAddedEvent.collect {
            snackbarHostState.showSnackbar("Bookmark added")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shakeResetEvent.collect {
            snackbarHostState.showSnackbar("Sleep timer reset")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background),
    ) {
        // The top bar is fixed chrome rather than the first scrolling row: with
        // an option panel open the page is taller than the screen, and a
        // scrolling header ended up sliced in half at the top of the viewport.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(pageScroll)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = TopBarHeight + 10.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CoverWithProgressRing(state = state)

            Spacer(Modifier.height(24.dp))

            NowPlayingTitleBlock(
                state = state,
                onOpenChapters = { showChapters = true },
            )

            Spacer(Modifier.height(24.dp))

            // The Up-next countdown lives in the Next row under the scrubber.
            state.statusMessage?.takeIf { state.upNext == null }?.let { message ->
                Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (state.phase == PlaybackPhase.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.phase == PlaybackPhase.FAILED) {
                    androidx.compose.material3.TextButton(onClick = viewModel::togglePlayPause) { Text("Retry playback") }
                    state.libraryItemId?.let { id ->
                        androidx.compose.material3.TextButton(onClick = { onOpenBook(id) }) { Text("Choose source or download") }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            ChapterScrubberBar(
                state = state,
                onSeekTo = viewModel::seekTo,
                onSelectChapter = viewModel::seekToChapter,
            )

            if (nextUp != null || state.upNext != null) {
                Spacer(Modifier.height(8.dp))
                NextUpSlot(
                    nextUp = nextUp,
                    upNext = state.upNext,
                    onClearPick = viewModel::clearPlayNext,
                    onCancelUpNext = viewModel::cancelUpNext,
                    onPlayUpNextNow = viewModel::playUpNextNow,
                )
            }

            Spacer(Modifier.height(22.dp))

            TransportControls(
                state = state,
                onPreviousChapter = viewModel::previousChapter,
                onReplay = { viewModel.seekBy(-state.rewindSeconds * 1_000L) },
                onPlayPause = viewModel::togglePlayPause,
                onForward = { viewModel.seekBy(state.forwardSeconds * 1_000L) },
                onNextChapter = viewModel::nextChapter,
            )

            Spacer(Modifier.height(24.dp))

            PlayerUtilityChips(
                state = state,
                bookmarkCount = bookmarks.size,
                onSelectSpeed = viewModel::selectPlaybackSpeed,
                onSetSleepTimer = viewModel::setSleepTimer,
                onExtendSleepTimer = viewModel::extendSleepTimer,
                onSetVolumeBoost = viewModel::setVolumeBoost,
                onSetEqualizer = viewModel::setEqualizer,
                onToggleSkipSilence = viewModel::toggleSkipSilence,
                onOpenNotes = { showBookmarks = true },
                onOpenChapters = { showChapters = true },
                pageScroll = pageScroll,
            )
        }

        // Opaque so scrolled content passes underneath rather than through it.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Background)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            PlayerTopBar(
                onNavigateBack = onNavigateBack,
                onAddBookmark = viewModel::addBookmark,
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }

    if (showChapters && state.canSkipChapter) {
        ChapterSheet(
            chapters = state.chapters,
            currentChapterIndex = state.currentChapterIndex,
            durationMs = state.durationMs,
            onDismiss = { showChapters = false },
            onSelectChapter = { index ->
                viewModel.seekToChapter(index)
                showChapters = false
            },
        )
    }

    if (showBookmarks) {
        BookmarkSheet(
            bookmarks = bookmarks,
            allowHighlights = false,
            onDismiss = { showBookmarks = false },
            onAddBookmark = viewModel::addBookmark,
            onJumpToBookmark = { bookmark ->
                viewModel.jumpToBookmark(bookmark)
                showBookmarks = false
            },
            onSaveBookmarkNote = viewModel::updateBookmarkNote,
            onDeleteBookmark = viewModel::deleteBookmark,
        )
    }
}

// ─── Chrome ──────────────────────────────────────────────────────

/** 44dp button + the 4dp padding either side of the fixed bar. */
private val TopBarHeight = 52.dp

@Composable
private fun PlayerTopBar(
    onNavigateBack: () -> Unit,
    onAddBookmark: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            onClick = onNavigateBack,
        )
        Text(
            text = "NOW PLAYING",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
            color = OnSurfaceVariant,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        CircleIconButton(
            icon = Icons.Filled.BookmarkAdd,
            contentDescription = "Bookmark current position",
            onClick = onAddBookmark,
        )
    }
}

@Composable
private fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = OnSurface,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceContainerHigh)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(22.dp))
            .clickable(onClickLabel = contentDescription, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(19.dp))
    }
}

// ─── Cover + book progress ring ──────────────────────────────────

/**
 * The ring reads whole-book progress; chapter-level position lives in the
 * segmented scrubber below, so the two never say the same thing twice.
 */
@Composable
private fun CoverWithProgressRing(state: PlaybackState) {
    val fraction = bookProgressFraction(state)

    Box(
        modifier = Modifier
            .fillMaxWidth(0.72f)
            .widthIn(max = 300.dp)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 4.dp.toPx()
            val radius = size.minDimension / 2f - strokePx
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(
                color = OutlineVariant,
                radius = radius,
                center = center,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(2.dp.toPx(), 7.dp.toPx()),
                    ),
                ),
            )

            if (fraction > 0f) {
                val topLeft = Offset(center.x - radius, center.y - radius)
                val arcSize = Size(radius * 2f, radius * 2f)
                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(PrimaryContainer, PrimaryFixed),
                        start = topLeft,
                        end = Offset(topLeft.x + arcSize.width, topLeft.y + arcSize.height),
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                val headRadians = Math.toRadians((-90f + 360f * fraction).toDouble())
                drawCircle(
                    color = PrimaryFixed,
                    radius = 5.dp.toPx(),
                    center = Offset(
                        center.x + radius * cos(headRadians).toFloat(),
                        center.y + radius * sin(headRadians).toFloat(),
                    ),
                )
            }
        }

        // Covers are portrait and drawn with ContentScale.Fit, so the art is
        // inscribed in the ring at 2:3 rather than letterboxed into a square.
        ForgeCoverImage(
            url = state.coverUrl,
            fallbackLabel = state.currentTitle.ifBlank { "Now playing" },
            modifier = Modifier
                .fillMaxHeight(0.76f)
                .aspectRatio(2f / 3f),
            shape = RoundedCornerShape(18.dp),
        )
    }
}

@Composable
private fun NowPlayingTitleBlock(
    state: PlaybackState,
    onOpenChapters: () -> Unit,
) {
    val chapterLabel = PlaybackUx.displayCurrentChapterLabel(state)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.hasChapters) {
            val eyebrow = if (chapterLabel.isNotBlank()) {
                chapterLabel
            } else {
                chapterFallbackLabel(state.chapters)
            }
            Text(
                text = eyebrow.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                color = Primary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    // Only a book with more than one chapter has a list behind this label;
                    // a single whole-book chapter would advertise a sheet that cannot open.
                    .then(
                        if (state.canSkipChapter) {
                            Modifier.clickable(
                                onClickLabel = "Open chapters list, current chapter $eyebrow",
                                role = Role.Button,
                                onClick = onOpenChapters,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
        }

        Text(
            text = state.currentTitle.ifBlank { "Nothing playing" },
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp, lineHeight = 30.sp),
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )

        if (state.currentAuthor.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = state.currentAuthor,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ─── Chapter-segmented scrubber ──────────────────────────────────

private val SegmentTouchHeight = 26.dp
private val CurrentSegmentHeight = 9.dp
private val SegmentHeight = 5.dp

@Composable
private fun ChapterScrubberBar(
    state: PlaybackState,
    onSeekTo: (Long) -> Unit,
    onSelectChapter: (Int) -> Unit,
) {
    val model = remember(state.positionMs, state.durationMs, state.chapters, state.currentChapterIndex) {
        ChapterScrubber.model(state)
    }
    val progress = PlaybackUx.progressMetrics(state)
    val canSeek = progress.chapterDurationMs > 0L
    var scrubFraction by remember { mutableStateOf<Float?>(null) }

    val displayedPositionMs = scrubFraction
        ?.let { PlaybackUx.scrubPositionMs(progress, it) }
        ?: state.positionMs.coerceAtLeast(0L)
    val bookRemainingMs = if (state.durationMs > 0L) {
        (state.durationMs - displayedPositionMs).coerceAtLeast(0L)
    } else {
        progress.bookRemainingMs
    }
    val chapterRemainingMs = (progress.currentChapterEndMs - displayedPositionMs).coerceAtLeast(0L)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SegmentTouchHeight),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (model.hasEarlierChapters) {
                WindowEllipsis()
            }
            model.segments.forEach { segment ->
                val liveFill = if (segment.isCurrent && scrubFraction != null) {
                    scrubFraction!!
                } else {
                    segment.fillFraction
                }
                if (segment.isCurrent) {
                    CurrentSegment(
                        segment = segment,
                        fillFraction = liveFill,
                        canSeek = canSeek,
                        modifier = Modifier.weight(segment.weight),
                        onScrubChange = { scrubFraction = it },
                        onScrubFinished = { fraction ->
                            onSeekTo(PlaybackUx.scrubPositionMs(progress, fraction))
                            scrubFraction = null
                        },
                        onScrubCancelled = { scrubFraction = null },
                    )
                } else {
                    ChapterSegment(
                        segment = segment,
                        modifier = Modifier.weight(segment.weight),
                        onClick = { onSelectChapter(segment.chapterIndex) },
                    )
                }
            }
            if (model.hasLaterChapters) {
                WindowEllipsis()
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = PlaybackUx.formatTime(displayedPositionMs),
                color = Primary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "-${PlaybackUx.formatTime(bookRemainingMs)}",
                color = OnSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }

        if (model.hasChapters && progress.isChapterRelative) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${PlaybackUx.formatTime(chapterRemainingMs)} left in chapter",
                color = OnSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun CurrentSegment(
    segment: ScrubberSegment,
    fillFraction: Float,
    canSeek: Boolean,
    modifier: Modifier,
    onScrubChange: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
    onScrubCancelled: () -> Unit,
) {
    // Seek semantics deliberately match the slider this replaced: press or drag
    // scrubs within the current chapter, never across the whole book.
    //
    // One gesture loop rather than detectTapGestures + detectHorizontalDrag:
    // run concurrently, the tap detector consumes the down event and the drag
    // never starts. The callbacks are read through rememberUpdatedState so the
    // handler never has to be keyed on the position, which ticks every second
    // and would otherwise cancel a drag in progress.
    val currentOnChange by rememberUpdatedState(onScrubChange)
    val currentOnFinished by rememberUpdatedState(onScrubFinished)
    val currentOnCancelled by rememberUpdatedState(onScrubCancelled)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .semantics {
                contentDescription = if (segment.chapterIndex == ScrubberSegment.NO_CHAPTER) {
                    "Seek within book"
                } else {
                    "Seek within current chapter, ${segment.label}"
                }
            }
            .pointerInput(canSeek) {
                if (!canSeek) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    var fraction = (down.position.x / width).coerceIn(0f, 1f)
                    currentOnChange(fraction)
                    while (true) {
                        val change = awaitPointerEvent().changes
                            .firstOrNull { it.id == down.id }
                        if (change == null) {
                            currentOnCancelled()
                            break
                        }
                        if (!change.pressed) {
                            currentOnFinished(fraction)
                            break
                        }
                        if (change.positionChange() != Offset.Zero) {
                            fraction = (change.position.x / width).coerceIn(0f, 1f)
                            change.consume()
                            currentOnChange(fraction)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CurrentSegmentHeight)
                .clip(RoundedCornerShape(99.dp))
                .background(WhiteOverlay10),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fillFraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(99.dp))
                    .background(Brush.horizontalGradient(listOf(PrimaryContainer, PrimaryFixed))),
            )
        }
    }
}

@Composable
private fun ChapterSegment(
    segment: ScrubberSegment,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val played = segment.fillFraction >= 1f
    val label = "Jump to ${segment.label}"

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SegmentHeight)
                .clip(RoundedCornerShape(99.dp))
                .background(
                    if (played) {
                        Brush.horizontalGradient(listOf(PrimaryContainer, PrimaryFixed))
                    } else {
                        Brush.horizontalGradient(listOf(WhiteOverlay10, WhiteOverlay10))
                    },
                ),
        )
    }
}

/** Marks that the window is showing only part of a longer chapter list. */
@Composable
private fun WindowEllipsis() {
    Text(
        text = "…",
        style = MaterialTheme.typography.labelSmall,
        color = OnSurfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.padding(horizontal = 1.dp),
        textAlign = TextAlign.Center,
    )
}

// ─── Transport ───────────────────────────────────────────────────

@Composable
private fun TransportControls(
    state: PlaybackState,
    onPreviousChapter: () -> Unit,
    onReplay: () -> Unit,
    onPlayPause: () -> Unit,
    onForward: () -> Unit,
    onNextChapter: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkipButton(
            icon = Icons.Filled.SkipPrevious,
            contentDescription = "Previous chapter",
            enabled = state.canSkipChapter,
            onClick = onPreviousChapter,
        )
        SeekByButton(
            icon = Icons.AutoMirrored.Filled.RotateLeft,
            seconds = state.rewindSeconds,
            contentDescription = "Replay ${state.rewindSeconds} seconds",
            onClick = onReplay,
        )
        PlayPauseButton(isPlaying = state.showsPauseButton, onClick = onPlayPause)
        SeekByButton(
            icon = Icons.AutoMirrored.Filled.RotateRight,
            seconds = state.forwardSeconds,
            contentDescription = "Forward ${state.forwardSeconds} seconds",
            onClick = onForward,
        )
        SkipButton(
            icon = Icons.Filled.SkipNext,
            contentDescription = "Next chapter",
            enabled = state.canSkipChapter,
            onClick = onNextChapter,
        )
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, onClick: () -> Unit) {
    val label = if (isPlaying) "Pause" else "Play"
    Box(
        modifier = Modifier
            .size(74.dp)
            .clip(RoundedCornerShape(37.dp))
            .background(Brush.linearGradient(listOf(PrimaryFixed, PrimaryContainer)))
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = label,
            tint = OnPrimary,
            modifier = Modifier.size(30.dp),
        )
    }
}

/**
 * Circular arrow with the configured seek window written inside it, so the
 * button stays honest when rewind/forward are set to something other than 10s.
 */
@Composable
private fun SeekByButton(
    icon: ImageVector,
    seconds: Int,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClickLabel = contentDescription, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = OnSurface,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = seconds.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = OnSurface,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun SkipButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(24.dp))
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
            modifier = Modifier.size(24.dp),
        )
    }
}

// ─── Utility chips ───────────────────────────────────────────────

@Composable
private fun PlayerUtilityChips(
    state: PlaybackState,
    bookmarkCount: Int,
    onSelectSpeed: (Float) -> Unit,
    onSetSleepTimer: (SleepTimerPreset) -> Unit,
    onExtendSleepTimer: () -> Unit,
    onSetVolumeBoost: (VolumeBoost) -> Unit,
    onSetEqualizer: (EqualizerSetting) -> Unit,
    onToggleSkipSilence: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenChapters: () -> Unit,
    pageScroll: ScrollState,
) {
    var expandedPanel by rememberSaveable { mutableStateOf<PlayerOptionPanel?>(null) }

    // The chips sit at the foot of the screen, so an expanded panel would open
    // below the fold. Scroll it into view rather than reordering the layout.
    LaunchedEffect(expandedPanel) {
        if (expandedPanel != null) {
            pageScroll.animateScrollTo(pageScroll.maxValue)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Wraps rather than scrolls: four chips plus the preset row overflow a
        // narrow phone, and an off-screen chip reads as clipping, not as a hint
        // that the row scrolls.
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val speedLabel = PlaybackUx.formatSpeed(state.playbackSpeed)
            PlayerChip(
                label = speedLabel,
                icon = Icons.Filled.Speed,
                // A speed other than normal is a setting that's on, like a running sleep timer.
                selected = expandedPanel == PlayerOptionPanel.Speed || PlaybackUx.isCustomSpeed(state.playbackSpeed),
                accessibilityLabel = "Playback speed, current $speedLabel",
                onClick = { expandedPanel = expandedPanel.toggle(PlayerOptionPanel.Speed) },
            )
            PlayerChip(
                label = sleepTimerChipLabel(state),
                icon = Icons.Filled.Timer,
                selected = expandedPanel == PlayerOptionPanel.SleepTimer ||
                    state.sleepTimerRemainingMs != null ||
                    state.sleepTimerIsEndOfChapter,
                accessibilityLabel = "Sleep timer, ${PlaybackUx.sleepTimerStatus(state)}",
                onClick = { expandedPanel = expandedPanel.toggle(PlayerOptionPanel.SleepTimer) },
            )
            val boostLabel = if (state.volumeBoost == VolumeBoost.OFF) "Boost" else state.volumeBoost.label
            PlayerChip(
                label = boostLabel,
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                selected = expandedPanel == PlayerOptionPanel.VolumeBoost || state.volumeBoost != VolumeBoost.OFF,
                accessibilityLabel = "Volume boost, ${state.volumeBoost.label}",
                onClick = { expandedPanel = expandedPanel.toggle(PlayerOptionPanel.VolumeBoost) },
            )
            val eqOn = state.equalizer.preset != EqualizerPreset.OFF
            PlayerChip(
                label = if (eqOn) state.equalizer.preset.label else "EQ",
                icon = Icons.Filled.Equalizer,
                selected = expandedPanel == PlayerOptionPanel.Equalizer || eqOn,
                accessibilityLabel = "Equalizer, ${state.equalizer.preset.label}",
                onClick = { expandedPanel = expandedPanel.toggle(PlayerOptionPanel.Equalizer) },
            )
            PlayerChip(
                label = "Skip silence",
                icon = Icons.Filled.GraphicEq,
                selected = state.skipSilence,
                checked = state.skipSilence,
                accessibilityLabel = "Skip silence, ${if (state.skipSilence) "on" else "off"}",
                onClick = onToggleSkipSilence,
            )
            PlayerChip(
                label = if (bookmarkCount == 0) "Note" else "Notes $bookmarkCount",
                icon = Icons.Filled.EditNote,
                // An action, not a setting: styled like Chapters, never as selected.
                selected = false,
                accessibilityLabel = if (bookmarkCount == 0) {
                    "Add a note"
                } else {
                    "Open audiobook bookmarks and notes, $bookmarkCount saved"
                },
                onClick = onOpenNotes,
            )
            if (state.canSkipChapter) {
                PlayerChip(
                    label = chapterFallbackLabel(state.chapters),
                    icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                    selected = false,
                    accessibilityLabel = "Open chapters list, ${chapterCountLabel(state.chapters.size)}",
                    onClick = onOpenChapters,
                )
            }
        }
        if (expandedPanel != null) {
            Spacer(Modifier.height(12.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                when (expandedPanel) {
                    PlayerOptionPanel.Speed -> {
                        PlaybackUx.audiobookSpeeds.forEach { speed ->
                            val label = PlaybackUx.formatSpeed(speed)
                            PlayerChip(
                                label = label,
                                selected = kotlin.math.abs(speed - state.playbackSpeed) < 0.001f,
                                accessibilityLabel = "Set playback speed to $label",
                                onClick = {
                                    onSelectSpeed(speed)
                                    expandedPanel = null
                                },
                            )
                        }
                    }
                    PlayerOptionPanel.SleepTimer -> {
                        PlayerChip(
                            // Turning off an automatic timer only lasts until tonight's window closes.
                            label = if (state.sleepTimerIsAutomatic) "Off for tonight" else "Off",
                            selected = state.sleepTimerRemainingMs == null && !state.sleepTimerIsEndOfChapter,
                            accessibilityLabel = if (state.sleepTimerIsAutomatic) {
                                "Turn the automatic sleep timer off for tonight. It starts again tomorrow night."
                            } else {
                                "Turn sleep timer off"
                            },
                            onClick = {
                                onSetSleepTimer(SleepTimerPreset.Off)
                                expandedPanel = null
                            },
                        )
                        if (state.hasChapters) {
                            PlayerChip(
                                label = "End of chapter",
                                selected = state.sleepTimerIsEndOfChapter,
                                accessibilityLabel = "Stop at end of current chapter",
                                onClick = {
                                    onSetSleepTimer(SleepTimerPreset.EndOfChapter)
                                    expandedPanel = null
                                },
                            )
                        }
                        if (state.sleepTimerRemainingMs != null && !state.sleepTimerIsEndOfChapter) {
                            PlayerChip(
                                label = "+10m",
                                selected = false,
                                accessibilityLabel = "Extend sleep timer by 10 minutes",
                                onClick = { onExtendSleepTimer() },
                            )
                        }
                        PlaybackUx.sleepTimerMinutes.forEach { minutes ->
                            PlayerChip(
                                label = "${minutes}m",
                                selected = !state.sleepTimerIsEndOfChapter &&
                                    state.sleepTimerDurationMinutes == minutes,
                                accessibilityLabel = "Set sleep timer for $minutes minutes",
                                onClick = {
                                    onSetSleepTimer(SleepTimerPreset.FixedDuration(minutes))
                                    expandedPanel = null
                                },
                            )
                        }
                    }
                    PlayerOptionPanel.VolumeBoost -> {
                        VolumeBoost.entries.forEach { boost ->
                            PlayerChip(
                                label = boost.label,
                                selected = boost == state.volumeBoost,
                                accessibilityLabel = "Set volume boost to ${boost.label}",
                                onClick = {
                                    onSetVolumeBoost(boost)
                                    expandedPanel = null
                                },
                            )
                        }
                    }
                    PlayerOptionPanel.Equalizer -> if (state.equalizerAvailable) {
                        EqualizerPreset.entries.forEach { preset ->
                            PlayerChip(
                                label = preset.label,
                                selected = preset == state.equalizer.preset,
                                accessibilityLabel = "Set equalizer to ${preset.label}",
                                onClick = { onSetEqualizer(state.equalizer.copy(preset = preset)) },
                            )
                        }
                        PlayerChip(
                            label = "This book only",
                            selected = state.equalizer.forThisBookOnly,
                            checked = state.equalizer.forThisBookOnly,
                            accessibilityLabel = "Equalizer for this book only, ${if (state.equalizer.forThisBookOnly) "on" else "off"}",
                            onClick = { onSetEqualizer(state.equalizer.copy(forThisBookOnly = !state.equalizer.forThisBookOnly)) },
                        )
                    }
                    null -> Unit
                }
            }
            if (expandedPanel == PlayerOptionPanel.Equalizer) {
                EqualizerDetails(state = state, onSetEqualizer = onSetEqualizer)
            }
            if (expandedPanel == PlayerOptionPanel.VolumeBoost) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Raises quiet recordings for this book. High boost can distort loud passages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

    }
}

/**
 * Compact chip wording. [PlaybackUx.sleepTimerStatus] reads as a sentence,
 * which is right for a11y but too long for a 38dp chip.
 */
internal fun sleepTimerChipLabel(state: PlaybackState): String {
    val label = when {
        state.sleepTimerIsFading -> "Fading"
        state.sleepTimerIsEndOfChapter -> "End of chapter"
        state.sleepTimerRemainingMs == null -> "Sleep"
        state.sleepTimerRemainingMs <= 0L -> "Stopping"
        else -> {
            val minutes = ((state.sleepTimerRemainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
            if (minutes >= 60L) "${minutes / 60L}h ${minutes % 60L}m".removeSuffix(" 0m") else "${minutes}m"
        }
    }
    // Set by the bedtime window, not by hand.
    return if (state.sleepTimerIsAutomatic && !state.sleepTimerIsFading) "Auto · $label" else label
}

@Composable
internal fun PlayerChip(
    label: String,
    selected: Boolean,
    accessibilityLabel: String = label,
    icon: ImageVector? = null,
    /** An on/off option that is on: a check replaces its icon, as on a Material filter chip. */
    checked: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = if (selected) Primary else OnSurfaceVariant
    val borderColor = if (selected) Primary.copy(alpha = 0.45f) else WhiteOverlay5
    val background = if (selected) Primary.copy(alpha = 0.14f) else SurfaceContainerHigh

    // 38dp chip centred in a 48dp row so the touch target stays accessible
    // while the visual keeps the mockup's lighter weight.
    Box(
        modifier = Modifier
            .height(48.dp)
            .semantics { contentDescription = accessibilityLabel }
            .clickable(onClickLabel = accessibilityLabel, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(background)
                .border(1.dp, borderColor, RoundedCornerShape(19.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (checked) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(15.dp).testTag(PlayerChipCheckTag),
                )
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(15.dp))
            }
            Text(
                text = label,
                color = contentColor,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

internal const val PlayerChipCheckTag = "player_chip_check"

// ─── Chapter sheet ───────────────────────────────────────────────

@Composable
private fun ChapterSheet(
    chapters: List<PlayerChapter>,
    currentChapterIndex: Int,
    durationMs: Long,
    onDismiss: () -> Unit,
    onSelectChapter: (Int) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight),
                shape = RoundedCornerShape(26.dp),
                color = SurfaceContainerHigh,
                tonalElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .padding(top = 18.dp, bottom = 12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Chapters",
                                color = OnSurface,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                chapterCountLabel(chapters.size),
                                color = OnSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.semantics {
                                contentDescription = "Close chapters list"
                            },
                        ) {
                            Text("Close", color = Primary)
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(chapters) { index, chapter ->
                            val selected = index == currentChapterIndex
                            val nextChapter = chapters.getOrNull(index + 1)
                            ChapterRow(
                                title = PlaybackUx.displayChapterTitle(chapter, index),
                                subtitle = PlaybackUx.chapterSubtitle(chapter, nextChapter, durationMs),
                                selected = selected,
                                accessibilityLabel = buildString {
                                    append("Select ")
                                    append(PlaybackUx.displayChapterTitle(chapter, index))
                                    append(", ")
                                    append(PlaybackUx.chapterSubtitle(chapter, nextChapter, durationMs))
                                    if (selected) append(", current chapter")
                                },
                                onClick = { onSelectChapter(index) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    accessibilityLabel: String = title,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Primary.copy(alpha = 0.14f) else Color.Transparent)
            .semantics {
                contentDescription = accessibilityLabel
            }
            .clickable(
                onClickLabel = accessibilityLabel,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = if (selected) Primary else OnSurface,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color = OnSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ─── Helpers ─────────────────────────────────────────────────────

internal fun bookProgressFraction(state: PlaybackState): Float = when {
    state.durationMs > 0L -> (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    else -> state.progressFraction.coerceIn(0f, 1f)
}

private fun chapterFallbackLabel(chapters: List<PlayerChapter>): String =
    if (chapters.isEmpty()) "Chapters" else chapterCountLabel(chapters.size)

/** Single-chapter books are common enough that "1 chapters" shows up in practice. */
internal fun chapterCountLabel(count: Int): String =
    if (count == 1) "1 chapter" else "$count chapters"

private enum class PlayerOptionPanel {
    Speed,
    SleepTimer,
    VolumeBoost,
    Equalizer,
}

/** Under the equalizer chips: why it's missing, or Custom's band sliders. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqualizerDetails(state: PlaybackState, onSetEqualizer: (EqualizerSetting) -> Unit) {
    Spacer(Modifier.height(6.dp))
    if (!state.equalizerAvailable) {
        Text(
            "The equalizer isn't available on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    Text(
        if (state.equalizer.forThisBookOnly) "Used for this book only." else "Used for every book without its own setting.",
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    if (state.equalizer.preset != EqualizerPreset.CUSTOM) return
    // Dragging changes only the sliders; the sound is set when a slider is let go.
    var levels by remember(state.equalizer.customDb) { mutableStateOf(state.equalizer.customDb) }
    EqualizerCurves.CUSTOM_FREQUENCIES_HZ.forEachIndexed { band, hz ->
        val label = if (hz >= 1_000) "${hz / 1_000} kHz" else "$hz Hz"
        val db = levels[band]
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant, modifier = Modifier.width(56.dp))
            Slider(
                value = db.toFloat(),
                onValueChange = { value -> levels = levels.toMutableList().also { it[band] = value.roundToInt() } },
                onValueChangeFinished = { onSetEqualizer(state.equalizer.copy(customDb = levels)) },
                valueRange = -EqualizerCurves.CUSTOM_RANGE_DB.toFloat()..EqualizerCurves.CUSTOM_RANGE_DB.toFloat(),
                // No tick dots: 24 of them crowded the track. Values still snap to whole decibels.
                colors = SliderDefaults.colors(thumbColor = Primary, activeTrackColor = Primary),
                track = { sliderState -> CenteredTrack(sliderState.value, sliderState.valueRange) },
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "$label, ${if (db > 0) "+" else ""}$db decibels" },
            )
            Text(
                "${if (db > 0) "+" else ""}$db dB",
                style = MaterialTheme.typography.labelMedium,
                color = OnSurface,
                modifier = Modifier.width(52.dp),
                textAlign = TextAlign.End,
            )
        }
    }
}

private fun PlayerOptionPanel?.toggle(panel: PlayerOptionPanel): PlayerOptionPanel? =
    if (this == panel) null else panel

/**
 * Where an equalizer band's fill starts and ends along the track, as
 * fractions: from the 0 dB centre to the value, so a flat band shows no
 * fill and a cut fills leftwards (lens ux-2026-11-01-4).
 */
internal fun centeredFill(value: Float, range: ClosedFloatingPointRange<Float>): Pair<Float, Float> {
    val span = range.endInclusive - range.start
    if (span <= 0f) return 0.5f to 0.5f
    val center = ((0f - range.start) / span).coerceIn(0f, 1f)
    val at = ((value - range.start) / span).coerceIn(0f, 1f)
    return minOf(center, at) to maxOf(center, at)
}

/** A slider track filled from 0 dB, with a small mark at the centre. */
@Composable
private fun CenteredTrack(value: Float, range: ClosedFloatingPointRange<Float>) {
    val (from, to) = centeredFill(value, range)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(16.dp),
    ) {
        val y = size.height / 2
        val thickness = 4.dp.toPx()
        drawLine(SurfaceContainerHighest, Offset(0f, y), Offset(size.width, y), thickness, StrokeCap.Round)
        if (to > from) {
            drawLine(Primary, Offset(size.width * from, y), Offset(size.width * to, y), thickness, StrokeCap.Round)
        }
        val center = size.width * centeredFill(0f, range).first
        drawLine(OnSurfaceVariant, Offset(center, y - 5.dp.toPx()), Offset(center, y + 5.dp.toPx()), 1.5.dp.toPx())
    }
}
