package com.forgeandfable.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.focusable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.domain.player.PlaybackState
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.player.PlayerChapter
import com.forgeandfable.domain.player.SleepTimerPreset
import com.forgeandfable.ui.components.BookmarkSheet
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest

// UI UX Batch 1: skip duration centralised. Currently a constant at 10s, matching
// the user's "Rewind after pause" setting default. If/when skip duration becomes
// user-configurable, swap this for a Flow read from PlayerViewModel and derive the
// label from the configured value.
private const val SKIP_DURATION_MS = 10_000L
private val SKIP_DURATION_LABEL: String
    get() = "${SKIP_DURATION_MS / 1000}s"

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onNavigateBack: () -> Unit,
) {
    val state by viewModel.playbackState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(pageScroll)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButtonSurface(onClick = onNavigateBack, size = 48.dp, radius = 24.dp) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            ForgeCoverImage(
                url = state.coverUrl,
                fallbackLabel = state.currentTitle.ifBlank { "Now playing" },
                modifier = Modifier
                    .fillMaxWidth(0.56f)
                    .heightIn(max = 320.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
            )

            Spacer(Modifier.height(22.dp))

            Text(
                state.currentTitle.ifBlank { "Nothing playing" },
                style = MaterialTheme.typography.headlineSmall,
                color = OnSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(6.dp))
            val currentChapterLabel = PlaybackUx.displayCurrentChapterLabel(state)
            if (state.hasChapters && currentChapterLabel.isNotBlank()) {
                ChapterMetadataButton(
                    label = currentChapterLabel,
                    accessibilityLabel = "Open chapters list, current chapter $currentChapterLabel",
                    onClick = { showChapters = true },
                )
            } else {
                Text(
                    primarySubtitle(state),
                    style = MaterialTheme.typography.titleMedium,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (currentChapterLabel.isNotBlank() && state.currentAuthor.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    state.currentAuthor,
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (state.hasChapters && state.currentChapter.isBlank()) {
                Spacer(Modifier.height(6.dp))
                ChapterMetadataButton(
                    label = chapterFallbackLabel(state.chapters),
                    accessibilityLabel = "Open chapters list, ${state.chapters.size} chapters",
                    compact = true,
                    onClick = { showChapters = true },
                )
            }

            Spacer(Modifier.height(24.dp))

            ProgressBar(
                state = state,
                onSeekTo = viewModel::seekTo,
            )

            Spacer(Modifier.height(24.dp))

            TransportControls(
                state = state,
                onPreviousChapter = viewModel::previousChapter,
                onReplay = { viewModel.seekBy(-state.rewindSeconds * 1_000L) },
                onPlayPause = viewModel::togglePlayPause,
                onForward = { viewModel.seekBy(state.forwardSeconds * 1_000L) },
                onNextChapter = viewModel::nextChapter,
            )

            Spacer(Modifier.height(22.dp))

            PlaybackOptions(
                state = state,
                onSelectSpeed = viewModel::selectPlaybackSpeed,
                onSetSleepTimer = viewModel::setSleepTimer,
                onExtendSleepTimer = viewModel::extendSleepTimer,
            )

            Spacer(Modifier.height(12.dp))

            // UI UX Batch 1: Notes chip switches presentation based on count.
            // Empty: dashed "Add a note" CTA (avoids the "0" reading as a bug).
            // Non-empty: existing counter chip pattern.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OptionChip(
                    label = "Bookmark",
                    selected = false,
                    accessibilityLabel = "Bookmark current position",
                    onClick = viewModel::addBookmark,
                )
                if (bookmarks.isEmpty()) {
                    AddNoteCta(onClick = { showBookmarks = true })
                } else {
                    OptionChip(
                        label = "Notes ${bookmarks.size}",
                        selected = showBookmarks,
                        accessibilityLabel = "Open audiobook bookmarks and notes",
                        onClick = { showBookmarks = true },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }

    if (showChapters && state.hasChapters) {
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

@Composable
private fun ProgressBar(
    state: PlaybackState,
    onSeekTo: (Long) -> Unit,
) {
    val progress = PlaybackUx.progressMetrics(state)
    val canSeek = progress.chapterDurationMs > 0L
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val displayedFraction = scrubFraction ?: progress.chapterProgressFraction.coerceIn(0f, 1f)
    val displayedPositionMs = PlaybackUx.scrubPositionMs(progress, displayedFraction)
    val displayedChapterPositionMs = (displayedPositionMs - progress.currentChapterStartMs)
        .coerceIn(0L, progress.chapterDurationMs)
    val displayedChapterRemainingMs = (progress.chapterDurationMs - displayedChapterPositionMs)
        .coerceAtLeast(0L)
    val displayedBookRemainingMs = if (state.durationMs > 0L) {
        (state.durationMs - displayedPositionMs).coerceAtLeast(0L)
    } else {
        progress.bookRemainingMs
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // UI UX Batch 3: skip-window markers. Two faint gold zones at each
        // end of the scrubber showing the 30s skip range. Lets users see the
        // skip window visually instead of guessing after they tap.
        Box(
            modifier = Modifier.fillMaxWidth(),
        ) {
            // Faint gold zones at the leading/trailing 30s of the scrubber.
            val chapterMs = progress.chapterDurationMs
            if (chapterMs > 0L) {
                val skipFraction = (SKIP_DURATION_MS.toFloat() / chapterMs.toFloat())
                    .coerceIn(0f, 0.5f)
                // Leading 30s window (left edge).
                Box(
                    modifier = Modifier
                        .fillMaxWidth(skipFraction)
                        .height(4.dp)
                        .align(Alignment.CenterStart)
                        .background(Primary.copy(alpha = 0.22f)),
                )
                // Trailing 30s window (right edge).
                Box(
                    modifier = Modifier
                        .fillMaxWidth(skipFraction)
                        .height(4.dp)
                        .align(Alignment.CenterEnd)
                        .background(Primary.copy(alpha = 0.22f)),
                )
            }
            Slider(
                value = displayedFraction,
                onValueChange = { scrubFraction = it.coerceIn(0f, 1f) },
                onValueChangeFinished = {
                    scrubFraction?.let { targetFraction ->
                        onSeekTo(PlaybackUx.scrubPositionMs(progress, targetFraction))
                    }
                    scrubFraction = null
                },
                valueRange = 0f..1f,
                enabled = canSeek,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = if (progress.isChapterRelative) {
                            "Seek within current chapter"
                        } else {
                            "Seek within book"
                        }
                    },
                colors = SliderDefaults.colors(
                    thumbColor = Primary,
                    activeTrackColor = PrimaryContainer,
                    inactiveTrackColor = SurfaceContainerHighest,
                    disabledThumbColor = OnSurfaceVariant,
                    disabledActiveTrackColor = SurfaceContainerHighest,
                    disabledInactiveTrackColor = SurfaceContainerHighest,
                ),
            )
        }

        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                PlaybackUx.formatTime(displayedChapterPositionMs),
                color = OnSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                "-${PlaybackUx.formatTime(displayedChapterRemainingMs)}",
                color = OnSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = PlaybackUx.bookRemainingLabel(displayedBookRemainingMs),
            color = OnSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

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
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerControlButton(
            Icons.Filled.SkipPrevious,
            "Previous chapter",
            enabled = state.hasChapters,
        ) { onPreviousChapter() }
        PlayerControlButton(Icons.Filled.Replay10, "Replay ${state.rewindSeconds}s", subtitle = "${state.rewindSeconds}s", onClick = onReplay)
        PlayerControlButton(
            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (state.isPlaying) "Pause" else "Play",
            large = true,
            onClick = onPlayPause,
        )
        PlayerControlButton(Icons.Filled.Forward10, "Forward ${state.forwardSeconds}s", subtitle = "${state.forwardSeconds}s", onClick = onForward)
        PlayerControlButton(
            Icons.Filled.SkipNext,
            "Next chapter",
            enabled = state.hasChapters,
        ) { onNextChapter() }
    }
}

@Composable
private fun PlaybackOptions(
    state: PlaybackState,
    onSelectSpeed: (Float) -> Unit,
    onSetSleepTimer: (SleepTimerPreset) -> Unit,
    onExtendSleepTimer: () -> Unit,
) {
    var expandedPanel by rememberSaveable { mutableStateOf<PlayerOptionPanel?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val speedLabel = PlaybackUx.formatSpeed(state.playbackSpeed)
            OptionChip(
                label = "Speed $speedLabel",
                selected = expandedPanel == PlayerOptionPanel.Speed,
                accessibilityLabel = "Playback speed, current $speedLabel",
                onClick = {
                    expandedPanel = expandedPanel.toggle(PlayerOptionPanel.Speed)
                },
            )
            val sleepTimerLabel = PlaybackUx.sleepTimerStatus(state)
            OptionChip(
                label = "Sleep $sleepTimerLabel",
                selected = expandedPanel == PlayerOptionPanel.SleepTimer,
                accessibilityLabel = "Sleep timer, current $sleepTimerLabel",
                onClick = {
                    expandedPanel = expandedPanel.toggle(PlayerOptionPanel.SleepTimer)
                },
            )
        }

        if (expandedPanel != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (expandedPanel) {
                    PlayerOptionPanel.Speed -> {
                        PlaybackUx.audiobookSpeeds.forEach { speed ->
                            val label = PlaybackUx.formatSpeed(speed)
                            OptionChip(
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
                        OptionChip(
                            label = "Off",
                            selected = state.sleepTimerRemainingMs == null && !state.sleepTimerIsEndOfChapter,
                            accessibilityLabel = "Turn sleep timer off",
                            onClick = {
                                onSetSleepTimer(SleepTimerPreset.Off)
                                expandedPanel = null
                            },
                        )
                        if (state.hasChapters) {
                            OptionChip(
                                label = "End of Chapter",
                                selected = state.sleepTimerIsEndOfChapter,
                                accessibilityLabel = "Stop at end of current chapter",
                                onClick = {
                                    onSetSleepTimer(SleepTimerPreset.EndOfChapter)
                                    expandedPanel = null
                                },
                            )
                        }
                        if (state.sleepTimerRemainingMs != null && !state.sleepTimerIsEndOfChapter) {
                            OptionChip(
                                label = "+10m",
                                selected = false,
                                accessibilityLabel = "Extend sleep timer by 10 minutes",
                                onClick = { onExtendSleepTimer() },
                            )
                        }
                        PlaybackUx.sleepTimerMinutes.forEach { minutes ->
                            OptionChip(
                                label = "${minutes}m",
                                selected = !state.sleepTimerIsEndOfChapter && state.sleepTimerDurationMinutes == minutes,
                                accessibilityLabel = "Set sleep timer for $minutes minutes",
                                onClick = {
                                    onSetSleepTimer(SleepTimerPreset.FixedDuration(minutes))
                                    expandedPanel = null
                                },
                            )
                        }
                    }
                    null -> Unit
                }
            }
        }
    }
}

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
                shape = RoundedCornerShape(24.dp),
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
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "${chapters.size} chapters",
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
                            Text("Close")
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
private fun ChapterMetadataButton(
    label: String,
    accessibilityLabel: String,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    // UI UX Batch 2: gold left-border so the chapter pill parses as the most
    // useful "where am I" signal on the player.
    Box(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(if (compact) 14.dp else 16.dp))
            .background(SurfaceContainerHigh),
    ) {
        // 3dp gold accent on the leading edge.
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .requiredWidth(3.dp)
                .background(Primary),
        )
        Row(
            modifier = Modifier
                .semantics {
                    contentDescription = accessibilityLabel
                }
                .clickable(
                    onClickLabel = accessibilityLabel,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(
                    horizontal = if (compact) 10.dp else 12.dp,
                    vertical = if (compact) 5.dp else 7.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open chapters",
                tint = OnSurfaceVariant,
                modifier = Modifier.size(if (compact) 16.dp else 18.dp),
            )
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
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) PrimaryContainer.copy(alpha = 0.24f) else Color.Transparent)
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

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    accessibilityLabel: String = label,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) Primary else SurfaceContainerHighest)
            .semantics {
                contentDescription = accessibilityLabel
            }
            .clickable(
                onClickLabel = accessibilityLabel,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Background else OnSurface,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

// UI UX Batch 1: empty-state CTA for the Notes row. Dashed gold border, primary-tinted
// label, gold icon. Replaces the previous "Notes 0" chip which read as a bug.
@Composable
private fun AddNoteCta(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Primary.copy(alpha = 0.08f))
            .border(
                width = 1.dp,
                color = Primary.copy(alpha = 0.5f),
                shape = RoundedCornerShape(24.dp),
            )
            .clickable(
                onClickLabel = "Add a note",
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = null,
            tint = Primary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "Add a note",
            color = Primary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlayerControlButton(
    imageVector: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    large: Boolean = false,
    enabled: Boolean = true,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButtonSurface(
            size = if (large) 64.dp else 48.dp,
            radius = if (large) 32.dp else 24.dp,
            enabled = enabled,
            background = when {
                !enabled -> SurfaceContainerHighest
                large -> Primary
                else -> SurfaceContainerHigh
            },
            onClick = onClick,
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = when {
                    !enabled -> OnSurfaceVariant
                    large -> Background
                    else -> OnSurface
                },
                modifier = Modifier.size(if (large) 34.dp else 24.dp),
            )
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = OnSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun IconButtonSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    radius: Dp = 20.dp,
    enabled: Boolean = true,
    background: Color = SurfaceContainerHigh,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(background)
            .focusable()
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private fun primarySubtitle(state: PlaybackState): String =
    PlaybackUx.displayCurrentChapterLabel(state).ifBlank { state.currentAuthor }

private fun chapterFallbackLabel(chapters: List<PlayerChapter>): String =
    if (chapters.isEmpty()) "Chapters" else "${chapters.size} chapters"

private enum class PlayerOptionPanel {
    Speed,
    SleepTimer,
}

private fun PlayerOptionPanel?.toggle(panel: PlayerOptionPanel): PlayerOptionPanel? =
    if (this == panel) null else panel
