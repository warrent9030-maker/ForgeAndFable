package com.forgeandfable.ui.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.AudibleDescriptionPolicy
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.AudiobookDeliveryPreferenceResolver
import com.forgeandfable.domain.player.CachedDebridStreamPolicy
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.components.MiniPlayerVisibility
import com.forgeandfable.ui.model.downloadStateLabel
import com.forgeandfable.ui.model.isSavedInLibrary
import com.forgeandfable.ui.model.libraryActionLabel
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnError
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.Warning
import java.io.File
import java.util.Locale

@Composable
fun BookDetailScreen(
    viewModel: BookDetailViewModel,
    itemId: Long,
    onNavigateBack: () -> Unit,
    onNavigateToReader: (Long) -> Unit,
    onNavigateToPlayer: () -> Unit,
    onNavigateToSources: () -> Unit,
    onNavigateToAuthor: (String) -> Unit,
    onNavigateToNarrator: (String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playbackState.collectAsStateWithLifecycle()

    LaunchedEffect(itemId) {
        viewModel.loadItem(itemId)
    }

    val scrollState = rememberScrollState()

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(bottom = 80.dp),
        ) {
            // ── Top Bar ────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(SurfaceContainerHigh)
                        .clickable { onNavigateBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Loading…", color = OnSurfaceVariant)
                }
            } else {
                val item = uiState.item
                if (item == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Book not found", color = OnSurfaceVariant)
                    }
                } else {
                    // ── Cover ──────────────────────────────────
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                ForgeCoverImage(
                    url = item.coverUrl,
                    fallbackLabel = item.title,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(Modifier.height(20.dp))

            // ── Title + Author ─────────────────────────────────
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.author,
                    style = MaterialTheme.typography.titleMedium,
                    color = Primary,
                    modifier = Modifier.clickable { onNavigateToAuthor(item.author) },
                )
                if (item.narrator.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Narrated by ${item.narrator}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Primary,
                        modifier = Modifier.clickable { onNavigateToNarrator(item.narrator.split(',').first().trim()) },
                    )
                }
                if (item.seriesName.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = formatSeriesLabel(item.seriesName, item.seriesNumber),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
                BookDetailControlPanel(
                    item = item,
                    downloadProgress = uiState.downloadProgress,
                    isSavingMetadata = uiState.isSavingMetadata,
                    isStreamResolving = uiState.streamResolvingSourceId != null,
                    onLibraryClick = viewModel::saveToLibrary,
                    onPrimaryClick = {
                        when {
                            uiState.streamResolvingSourceId != null -> Unit

                            item.canOpenLocalMedia() && item.mediaType == MediaType.AUDIOBOOK ->
                                viewModel.streamRecommended()

                            item.mediaType == MediaType.AUDIOBOOK ->
                                viewModel.streamRecommended()

                            item.canOpenLocalMedia() ->
                                onNavigateToReader(item.id.takeIf { it > 0 } ?: itemId)

                            item.downloadStatus == DownloadStatus.FAILED ->
                                viewModel.retryPendingDownload()

                            item.canStartDownloadFromPanel() ->
                                viewModel.addSource(item)

                            !item.isSavedInLibrary() ->
                                viewModel.saveToLibrary()
                        }
                    },
                    onEditClick = viewModel::openMetadataEditor,
                )
            }

            Spacer(Modifier.height(16.dp))

            // ── Metadata Chips ────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val chips = buildList {
                    add(item.format.name)
                    item.language.takeIf(String::isNotBlank)?.let(::add)
                    item.edition.takeIf(String::isNotBlank)?.let(::add)
                    item.abridged?.let { add(if (it) "Abridged" else "Unabridged") }
                    if (item.mediaType == MediaType.AUDIOBOOK && item.durationMs > 0) {
                        add(formatDuration(item.durationMs))
                    }
                    if (item.mediaType == MediaType.AUDIOBOOK && uiState.chapterCount > 0) {
                        val noun = if (uiState.chapterCount == 1) "chapter" else "chapters"
                        add("${uiState.chapterCount} $noun")
                    }
                    add(item.source.name.replace("_", " "))
                }
                chips.forEach { label ->
                    MetadataChip(label = label)
                }
            }

            Spacer(Modifier.height(20.dp))

            // ── Description ────────────────────────────────────
            AudibleDescriptionPolicy.displayableSynopsis(item.description)?.let { synopsis ->
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    Text(
                        "Synopsis",
                        style = MaterialTheme.typography.titleSmall,
                        color = OnSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(24.dp))
            }

            // ── Sources Section ────────────────────────────────
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    "Sources",
                    style = MaterialTheme.typography.titleSmall,
                    color = OnSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))

                val hasSourceItems = uiState.sources.any { it.items.isNotEmpty() }
                val failedSourceCount = uiState.sources.count { it.error != null }
                val showAlternativeSources = remember(item.id) { mutableStateOf(false) }

                if (uiState.sourcesLoading) {
                    Text(
                        "Searching sources…",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                } else if (uiState.sources.isEmpty()) {
                    Text(
                        "No sources configured. Add scrapers in the Sources tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant.copy(alpha = 0.6f),
                    )
                    Spacer(Modifier.height(8.dp))
                    ActionButton(
                        label = "Manage Sources",
                        enabled = true,
                        onClick = onNavigateToSources,
                    )
                } else {
                    val recommendation = SourceRecommendationPolicy.recommend(
                        target = uiState.item,
                        sources = uiState.sources,
                        torBoxEnabled = uiState.torBoxEnabled,
                        realDebridEnabled = uiState.realDebridEnabled,
                    )
                    if (item.mediaType == MediaType.AUDIOBOOK) {
                        DeliveryPreferenceSelector(
                            globalPreference = uiState.globalDeliveryPreference,
                            override = uiState.deliveryOverride,
                            onSelect = viewModel::setDeliveryOverride,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    val effectivePreference = AudiobookDeliveryPreferenceResolver.resolve(
                        global = uiState.globalDeliveryPreference,
                        override = uiState.deliveryOverride,
                    )
                    LaunchedEffect(recommendation) {
                        if (recommendation == null) showAlternativeSources.value = true
                    }
                    recommendation?.let { recommended ->
                        RecommendedSourceCard(
                            target = uiState.item,
                            recommendation = recommended,
                            isAdding = uiState.sourceAddingId == recommended.candidate.sourceId,
                            resolvingSourceId = uiState.streamResolvingSourceId,
                            preference = effectivePreference,
                            torBoxEnabled = uiState.torBoxEnabled,
                            realDebridEnabled = uiState.realDebridEnabled,
                            onStreamRecommended = viewModel::streamRecommended,
                            onStreamExact = viewModel::streamSource,
                            onDownload = viewModel::downloadSource,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (!showAlternativeSources.value) {
                            val alternativeCount = uiState.sources.sumOf { source ->
                                SourceResultDeduper.dedupe(source.items).count { candidate ->
                                    !candidate.matchesSource(recommended.candidate)
                                }
                            }
                            if (alternativeCount > 0) {
                                TextButton(onClick = { showAlternativeSources.value = true }) {
                                    Text("Choose another version ($alternativeCount)")
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                    if (showAlternativeSources.value) {
                        uiState.sources.forEach { source ->
                            SourceResultCard(
                                target = uiState.item,
                                source = source,
                                excludedCandidate = recommendation?.candidate,
                                addingSourceId = uiState.sourceAddingId,
                                resolvingSourceId = uiState.streamResolvingSourceId,
                                preference = effectivePreference,
                                torBoxEnabled = uiState.torBoxEnabled,
                                realDebridEnabled = uiState.realDebridEnabled,
                                onStream = viewModel::streamSource,
                                onDownload = viewModel::downloadSource,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if (failedSourceCount > 0) {
                        SourceFailureSummary(
                            failedCount = failedSourceCount,
                            allFailed = !hasSourceItems,
                            onRetry = viewModel::retrySourceSearch,
                            onManageSources = onNavigateToSources,
                        )
                    }
                }
                uiState.sourceActionMessage?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    DownloadProgressStatus(
                        message = message,
                        progress = uiState.downloadProgress,
                    )
                }
                if (uiState.pendingFiles.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    PendingFilePicker(
                        files = uiState.pendingFiles,
                        onSelect = viewModel::chooseDebridFile,
                    )
                }
                uiState.sourceActionError?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = SourceErrorPresenter.safePrimaryMessage(raw = message, fallback = message),
                        style = MaterialTheme.typography.bodySmall,
                        color = Error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    uiState.failedStreamSource?.let { failedSource ->
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RetryActionButton(
                                label = when {
                                    AudiobookSourceActionPolicy.isStreamEligible(failedSource) -> "Retry Stream"
                                    CachedDebridStreamPolicy.canAttemptDebridStream(
                                        source = failedSource,
                                        torBoxEnabled = uiState.torBoxEnabled,
                                        realDebridEnabled = uiState.realDebridEnabled,
                                    ) -> "Retry Stream"
                                    else -> "Add & Download"
                                },
                                enabled = uiState.streamResolvingSourceId == null &&
                                    (
                                        AudiobookSourceActionPolicy.isStreamEligible(failedSource) ||
                                            CachedDebridStreamPolicy.canAttemptDebridStream(
                                                source = failedSource,
                                                torBoxEnabled = uiState.torBoxEnabled,
                                                realDebridEnabled = uiState.realDebridEnabled,
                                            ) ||
                                            DownloadSourcePolicy.canStartDownload(
                                                failedSource,
                                                uiState.torBoxEnabled,
                                                uiState.realDebridEnabled,
                                            )
                                        ),
                                onClick = viewModel::retryFailedStream,
                            )
                            ActionButton(
                                label = "Download this source",
                                enabled = DownloadSourcePolicy.canStartDownload(
                                    failedSource,
                                    uiState.torBoxEnabled,
                                    uiState.realDebridEnabled,
                                ),
                                onClick = { viewModel.downloadSource(failedSource) },
                            )
                        }
                        TextButton(onClick = { showAlternativeSources.value = true }) {
                            Text("Choose another version")
                        }
                    } ?: RetryActionButton(
                        enabled = true,
                        onClick = viewModel::retryPendingDownload,
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
                }
            }
        }

        if (MiniPlayerVisibility.shouldShow(
                isPlaying = playerState.isPlaying,
                durationMs = playerState.durationMs,
                hasTitle = playerState.currentTitle.isNotBlank(),
            )
        ) {
            val playbackProgress = PlaybackUx.progressMetrics(playerState)
            val currentChapterLabel = PlaybackUx.displayCurrentChapterLabel(playerState)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            ) {
                MiniPlayer(
                    title = playerState.currentTitle.ifBlank { "Nothing playing" },
                    subtitle = currentChapterLabel.ifBlank { playerState.currentAuthor },
                    progressFraction = playbackProgress.chapterProgressFraction,
                    trailingSubtitle = PlaybackUx.bookRemainingLabel(playbackProgress.bookRemainingMs),
                    isPlaying = playerState.isPlaying,
                    coverUrl = playerState.coverUrl,
                    onPlayPauseClick = viewModel::togglePlayPause,
                    onReplay10Click = { viewModel.previousChapter() },
                    onForward10Click = { viewModel.nextChapter() },
                    onCloseClick = viewModel::stopPlayback,
                    onClick = onNavigateToPlayer,
                )
            }
        }

        uiState.metadataEditForm?.let { form ->
            MetadataEditDialog(
                form = form,
                error = uiState.metadataEditError,
                isSaving = uiState.isSavingMetadata,
                onFormChange = viewModel::updateMetadataDraft,
                onDismiss = viewModel::dismissMetadataEditor,
                onSave = viewModel::saveMetadata,
            )
        }

        uiState.pendingDownloadConfirmation?.let {
            AlertDialog(
                onDismissRequest = viewModel::dismissPendingDownload,
                title = { Text("Download without Wi-Fi?") },
                text = {
                    Text(
                        "You’re not connected to Wi-Fi. Downloading this item may use mobile data."
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::confirmPendingDownload) {
                        Text("Download anyway")
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissPendingDownload) {
                        Text("Cancel")
                    }
                },
            )
        }
    }
}

// ── Sub-composables ─────────────────────────────────────────────

@Composable
private fun BookDetailControlPanel(
    item: LibraryItemEntity,
    downloadProgress: Float?,
    isSavingMetadata: Boolean,
    isStreamResolving: Boolean,
    onLibraryClick: () -> Unit,
    onPrimaryClick: () -> Unit,
    onEditClick: () -> Unit,
) {
    val primaryState = item.primaryPanelAction(downloadProgress, isStreamResolving)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerHighest)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlPanelButton(
                icon = Icons.AutoMirrored.Filled.LibraryBooks,
                label = if (item.isSavedInLibrary()) "In Library" else "Add",
                enabled = !item.isSavedInLibrary(),
                onClick = onLibraryClick,
            )

            PrimaryControlPanelButton(
                state = primaryState,
                onClick = onPrimaryClick,
            )

            ControlPanelButton(
                icon = Icons.Filled.Edit,
                label = if (isSavingMetadata) "Saving" else "Edit",
                enabled = !isSavingMetadata,
                onClick = onEditClick,
            )
        }
    }
}

@Composable
private fun RowScope.ControlPanelButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) OnSurface else OnSurfaceVariant,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RowScope.PrimaryControlPanelButton(
    state: DetailPrimaryActionState,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(1f)
            .size(82.dp)
            .clickable(enabled = state.enabled, onClick = onClick),
    ) {
        PrimaryActionProgressRing(
            progress = state.progress,
            indeterminate = state.indeterminateProgress,
            modifier = Modifier.size(76.dp),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp),
        ) {
            if (state.indeterminateProgress) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = Primary,
                    strokeWidth = 3.dp,
                )
            } else {
                Icon(
                    imageVector = state.icon,
                    contentDescription = state.contentDescription,
                    tint = if (state.enabled) OnSurface else OnSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = state.label.uppercase(),
                color = OnSurfaceVariant,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 12.sp,
                letterSpacing = 0.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PrimaryActionProgressRing(
    progress: Float?,
    indeterminate: Boolean = false,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 4.dp,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "primary-action-ring")
    val sweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "primary-action-sweep",
    )

    Canvas(modifier = modifier) {
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f + 1.dp.toPx()
        val diameter = size.minDimension - (inset * 2f)
        val topLeft = Offset(
            x = (size.width - diameter) / 2f,
            y = (size.height - diameter) / 2f,
        )
        val arcSize = Size(diameter, diameter)

        drawArc(
            color = SurfaceContainer.copy(alpha = 0.95f),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx),
        )

        when {
            indeterminate -> drawArc(
                color = Primary,
                startAngle = sweep - 90f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            progress != null -> drawArc(
                color = Primary,
                startAngle = -90f,
                sweepAngle = progress.coerceIn(0f, 1f) * 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun DownloadProgressStatus(
    message: String,
    progress: Float?,
) {
    Column {
        Text(
            if (progress != null) "$message • ${progress.formatPercent()}" else message,
            style = MaterialTheme.typography.bodySmall,
            color = Primary,
        )
        if (progress != null) {
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(SurfaceContainerHighest),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(6.dp)
                        .background(PrimaryContainer),
                )
            }
        }
    }
}

@Composable
private fun MetadataChip(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainerHigh)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
        )
    }
}

@Composable
private fun MetadataEditDialog(
    form: MetadataEditForm,
    error: String?,
    isSaving: Boolean,
    onFormChange: (MetadataEditForm) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Metadata") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = form.title,
                    onValueChange = { onFormChange(form.copy(title = it)) },
                    label = { Text("Title") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.author,
                    onValueChange = { onFormChange(form.copy(author = it)) },
                    label = { Text("Author") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.narrator,
                    onValueChange = { onFormChange(form.copy(narrator = it)) },
                    label = { Text("Narrator(s)") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.language,
                    onValueChange = { onFormChange(form.copy(language = it)) },
                    label = { Text("Language") }, singleLine = true, enabled = !isSaving, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.edition,
                    onValueChange = { onFormChange(form.copy(edition = it)) },
                    label = { Text("Edition") }, singleLine = true, enabled = !isSaving, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onFormChange(form.copy(abridged = null)) }) { Text("Unknown") }
                    TextButton(onClick = { onFormChange(form.copy(abridged = false)) }) { Text("Unabridged") }
                    TextButton(onClick = { onFormChange(form.copy(abridged = true)) }) { Text("Abridged") }
                }
                OutlinedTextField(
                    value = form.description,
                    onValueChange = { onFormChange(form.copy(description = it)) },
                    label = { Text("Description") },
                    enabled = !isSaving,
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.seriesName,
                    onValueChange = { onFormChange(form.copy(seriesName = it)) },
                    label = { Text("Series") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.seriesNumber,
                    onValueChange = { onFormChange(form.copy(seriesNumber = it)) },
                    label = { Text("Series number") },
                    singleLine = true,
                    enabled = !isSaving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Series name and number control collection shelves in My Library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = Error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSave,
                enabled = !isSaving,
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isSaving) "Saving" else "Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun DeliveryPreferenceSelector(
    globalPreference: AudiobookDeliveryPreference,
    override: AudiobookDeliveryPreference?,
    onSelect: (AudiobookDeliveryPreference?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = when (override) {
        null -> "Use app default"
        AudiobookDeliveryPreference.STREAM_FIRST -> "Stream first"
        AudiobookDeliveryPreference.DOWNLOAD_FIRST -> "Download/local first"
    }
    Column {
        Text("Audiobook delivery", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
        Box {
            TextButton(onClick = { expanded = true }) { Text(label) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                listOf(
                    "Use app default" to null,
                    "Stream first" to AudiobookDeliveryPreference.STREAM_FIRST,
                    "Download/local first" to AudiobookDeliveryPreference.DOWNLOAD_FIRST,
                ).forEach { (choiceLabel, value) ->
                    DropdownMenuItem(
                        text = { Text(choiceLabel) },
                        onClick = {
                            expanded = false
                            onSelect(value)
                        },
                    )
                }
            }
        }
        if (override == null) {
            Text(
                text = "App default: ${if (globalPreference == AudiobookDeliveryPreference.STREAM_FIRST) "Stream first" else "Download/local first"}",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SourceResultCard(
    target: LibraryItemEntity?,
    source: SourceResult,
    excludedCandidate: LibraryItemEntity?,
    addingSourceId: String?,
    resolvingSourceId: String?,
    preference: AudiobookDeliveryPreference,
    torBoxEnabled: Boolean,
    realDebridEnabled: Boolean,
    onStream: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
) {
    // Dedupe upstream results before any display logic. Custom scraper providers
    // (Forge & Fable Best Search in particular) return up to 500 results per
    // query, often with the same book indexed under several slightly-different
    // titles, casings, or source labels. Without deduplication users see 5+
    // near-identical rows.
    val dedupedItems = SourceResultDeduper.dedupe(source.items).filterNot { item ->
        excludedCandidate?.let { item.matchesSource(it) } == true
    }
    if (dedupedItems.isEmpty() && source.error == null) return
    val lowConfidenceItems = if (target == null) {
        emptyList()
    } else {
        dedupedItems.filter { SourceTrustMapper.score(target, it) < SOURCE_MEDIUM_CONFIDENCE_SCORE }
    }
    val primaryItems = dedupedItems - lowConfidenceItems.toSet()
    val showAlternatives = remember(source.scraperName, dedupedItems.size) { mutableStateOf(false) }
    val visiblePrimaryItems = if (showAlternatives.value) primaryItems else primaryItems.take(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(16.dp),
    ) {
        // Header: scraper name + status
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = source.scraperName,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
            Text(
                text = if (source.error != null) "Error" else "${dedupedItems.size} results",
                style = MaterialTheme.typography.labelSmall,
                color = if (source.error != null) Error else Primary,
                maxLines = 1,
                textAlign = TextAlign.End,
            )
        }

        if (source.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = SourceErrorPresenter.safePrimaryMessage(raw = source.error, fallback = source.error),
                style = MaterialTheme.typography.bodySmall,
                color = Error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        visiblePrimaryItems.forEach { item ->
            SourceItemRow(
                target = target,
                source = source,
                item = item,
                isAdding = addingSourceId == item.sourceId,
                resolvingSourceId = resolvingSourceId,
                preference = preference,
                torBoxEnabled = torBoxEnabled,
                realDebridEnabled = realDebridEnabled,
                onStream = onStream,
                onDownload = onDownload,
            )
        }

        if (primaryItems.size > visiblePrimaryItems.size) {
            TextButton(onClick = { showAlternatives.value = true }) {
                Text("Choose another version (${primaryItems.size - visiblePrimaryItems.size} more)")
            }
        }

        if (lowConfidenceItems.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "More results",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            lowConfidenceItems.forEach { item ->
                SourceItemRow(
                    target = target,
                    source = source,
                    item = item,
                isAdding = addingSourceId == item.sourceId,
                resolvingSourceId = resolvingSourceId,
                preference = preference,
                torBoxEnabled = torBoxEnabled,
                realDebridEnabled = realDebridEnabled,
                onStream = onStream,
                onDownload = onDownload,
                )
            }
        }
    }
}

@Composable
private fun RecommendedSourceCard(
    target: LibraryItemEntity?,
    recommendation: SourceRecommendation,
    isAdding: Boolean,
    resolvingSourceId: String?,
    preference: AudiobookDeliveryPreference,
    torBoxEnabled: Boolean,
    realDebridEnabled: Boolean,
    onStreamRecommended: () -> Unit,
    onStreamExact: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Primary.copy(alpha = 0.12f))
            .padding(16.dp),
    ) {
        Text(
            text = "Recommended version",
            style = MaterialTheme.typography.labelLarge,
            color = Primary,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${recommendation.confidence} • ${recommendation.source.scraperName}",
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Why this version: ${recommendation.summary}",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SourceItemRow(
            target = target,
            source = recommendation.source,
            item = recommendation.candidate,
            isAdding = isAdding,
            resolvingSourceId = resolvingSourceId,
            preference = preference,
            torBoxEnabled = torBoxEnabled,
            realDebridEnabled = realDebridEnabled,
            onStream = onStreamExact,
            onDownload = onDownload,
            onPrimaryStream = onStreamRecommended,
        )
    }
}

@Composable
private fun SourceItemRow(
    target: LibraryItemEntity?,
    source: SourceResult,
    item: LibraryItemEntity,
    isAdding: Boolean,
    resolvingSourceId: String?,
    preference: AudiobookDeliveryPreference,
    torBoxEnabled: Boolean,
    realDebridEnabled: Boolean,
    onStream: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
    onPrimaryStream: (() -> Unit)? = null,
) {
    val trustScore = target?.let { SourceTrustMapper.score(it, item) }
    val trustLabel = trustScore?.let(SourceTrustMapper::confidenceLabel) ?: "Source available"
    val trustWarning = trustScore
        ?.takeIf { it < SOURCE_MEDIUM_CONFIDENCE_SCORE }
        ?.let { "Check the title and author before downloading." }

    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainerHigh)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(
                text = sourcePrimaryLine(item),
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            SourceTrustLabels(
                trustLabel = trustLabel,
                stateLabel = item.downloadStateLabel(),
            )
            sourceDetailLines(item, source.scraperName).forEach { line ->
                Spacer(Modifier.height(3.dp))
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            trustWarning?.let { warning ->
                Spacer(Modifier.height(3.dp))
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = Warning,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val actions = AudiobookSourceActionPolicy.resolve(
            preference = preference,
            source = item,
            resolvingSourceId = resolvingSourceId,
            torBoxEnabled = torBoxEnabled,
            realDebridEnabled = realDebridEnabled,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val streamClick = onPrimaryStream ?: { onStream(item) }
            val orderedActions = when {
                item.mediaType != MediaType.AUDIOBOOK -> listOf(AudiobookPrimarySourceAction.DOWNLOAD)
                actions.primaryAction == AudiobookPrimarySourceAction.STREAM -> listOf(
                    AudiobookPrimarySourceAction.STREAM,
                    AudiobookPrimarySourceAction.DOWNLOAD,
                )
                else -> listOf(
                    AudiobookPrimarySourceAction.DOWNLOAD,
                    AudiobookPrimarySourceAction.STREAM,
                )
            }
            orderedActions.forEach { action ->
                when (action) {
                    AudiobookPrimarySourceAction.STREAM -> ActionButton(
                        label = if (resolvingSourceId == AudiobookSourceOperationIdentity.key(item)) "Resolving" else "Stream",
                        enabled = actions.streamEnabled,
                        onClick = streamClick,
                    )
                    AudiobookPrimarySourceAction.DOWNLOAD -> ActionButton(
                        label = DownloadSourcePolicy.actionLabel(
                            item = item,
                            isAdding = isAdding,
                            torBoxEnabled = torBoxEnabled,
                            realDebridEnabled = realDebridEnabled,
                        ),
                        enabled = !isAdding && actions.downloadEnabled &&
                            item.downloadStatus !in inactiveDownloadStatuses &&
                            item.downloadStatus != DownloadStatus.DOWNLOADED,
                        onClick = { onDownload(item) },
                    )
                }
            }
        }
    }
}

private fun LibraryItemEntity.matchesSource(other: LibraryItemEntity): Boolean =
    (sourceId.isNotBlank() && sourceId == other.sourceId) ||
        (remoteUrl.isNullOrBlank().not() && remoteUrl == other.remoteUrl)

@Composable
private fun SourceTrustLabels(
    trustLabel: String,
    stateLabel: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SourceSignalChip(
            label = trustLabel,
            color = when (trustLabel) {
                "High confidence" -> Primary
                "Medium confidence" -> Warning
                "Low confidence" -> Error
                else -> OnSurfaceVariant
            },
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(6.dp))
        SourceSignalChip(
            label = stateLabel,
            color = OnSurfaceVariant,
        )
    }
}

@Composable
private fun SourceSignalChip(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SourceFailureSummary(
    failedCount: Int,
    allFailed: Boolean,
    onRetry: () -> Unit,
    onManageSources: () -> Unit,
) {
    val message = if (allFailed) {
        "No sources could be searched. Try again or manage your source providers."
    } else {
        "$failedCount source${if (failedCount == 1) "" else "s"} could not be searched."
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RetryActionButton(enabled = true, onClick = onRetry)
            ActionButton(label = "Manage Sources", enabled = true, onClick = onManageSources)
        }
    }
}

private fun sourcePrimaryLine(item: LibraryItemEntity): String {
    val title = cleanSourceTitle(item.title.trim())
    val author = item.author.trim()
    return when {
        title.isBlank() -> author.ifBlank { "Untitled source" }
        author.isBlank() ||
            author.equals("Unknown", ignoreCase = true) ||
            title.equals(author, ignoreCase = true) -> title
        title.contains(author, ignoreCase = true) -> title
        else -> "$title by $author"
    }
}

/**
 * Extract the indexer/source label (e.g. "Tcsv", "Knaben", "Nzbindex") from
 * a raw torrent title. These appear as short alphabetic segments in the
 * leading metadata portion, before the real title starts.
 */
private fun extractIndexerLabel(raw: String): String? {
    if (raw.isBlank()) return null
    val segments = raw.split("•", "|").map { it.trim() }.filter { it.isNotEmpty() }
    if (segments.size <= 1) return null

    val noiseKeywords = setOf(
        "audio", "ebook", "book", "standard", "pro", "direct",
        "torrent", "nzb", "usenet", "rss", "rssdler",
    )
    for (seg in segments) {
        val lower = seg.lowercase()
        if (lower in noiseKeywords) continue
        if (lower.matches(Regex("\\d+\\s*seeds?"))) continue
        if (lower.matches(Regex("\\d+\\s*seeders?"))) continue
        if (lower.matches(Regex("[a-z]{2,5}"))) return seg  // short label like "Tcsv"
        break  // hit a real title segment, stop looking
    }
    return null
}

/**
 * Strip leading metadata segments (format, quality, seeders, source labels)
 * from raw torrent titles, where leading segments duplicate structured fields.
 * Supports any JSON source format.
 */
private fun cleanSourceTitle(raw: String): String {
    if (raw.isBlank()) return raw
    val segments = raw.split("•", "|").map { it.trim() }.filter { it.isNotEmpty() }
    if (segments.size <= 1) return raw

    // Leading segments that are just metadata noise — short, keyword-ish.
    // Keep scanning until we hit something that looks like a real title.
    val noiseKeywords = setOf(
        "audio", "ebook", "book", "standard", "pro", "direct",
        "torrent", "nzb", "usenet", "rss", "rssdler",
    )
    var firstReal = 0
    for ((i, seg) in segments.withIndex()) {
        val lower = seg.lowercase()
        val isNoise = lower in noiseKeywords
            || lower.matches(Regex("\\d+\\s*seeds?"))
            || lower.matches(Regex("\\d+\\s*seeders?"))
            || lower.length <= 3
            || lower.matches(Regex("[a-z]{2,5}")) // short source labels like "tcsv", "knaben"
        if (!isNoise) {
            firstReal = i
            break
        }
        firstReal = i + 1
    }
    val cleaned = segments.drop(firstReal).joinToString(" - ").trim()
    return cleaned.ifBlank { raw }
}

private fun sourceDetailLines(item: LibraryItemEntity, @Suppress("UNUSED_PARAMETER") scraperName: String): List<String> {
    val parts = mutableListOf<String>()
    // Format (MP3, EPUB, etc.)
    if (item.format.name != "UNKNOWN") parts += item.format.name
    // File size
    item.fileSize.takeIf { it > 0L }?.let { parts += formatFileSize(it) }
    // Seeders — extracted from raw title since no structured field exists
    extractSeedsFromTitle(item.title)?.let { parts += it }
    // Indexer label extracted from raw title (e.g. "Tcsv", "Knaben")
    extractIndexerLabel(item.title)?.let { parts += it }
    val detail = parts.joinToString(" • ")
    return listOfNotNull(detail.takeIf { it.isNotBlank() })
}

/** Extract seed count from titles like "10 Seeds •" or "24 seeders". */
private fun extractSeedsFromTitle(title: String): String? {
    val match = Regex("(\\d+)\\s+[Ss]eeds?").find(title)
        ?: Regex("(\\d+)\\s+[Ss]eeders?").find(title)
    return match?.let { "${it.groupValues[1]} seeds" }
}

@Composable
private fun PendingFilePicker(
    files: List<DebridDownloadableFile>,
    onSelect: (DebridDownloadableFile) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(12.dp),
    ) {
        Text(
            "Choose Source File",
            style = MaterialTheme.typography.labelLarge,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        files.forEach { file ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceContainerHigh)
                    .clickable { onSelect(file) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        file.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${file.format.name} • ${formatFileSize(file.size)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                ActionButton(label = "Download", enabled = true) { onSelect(file) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ActionButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) Primary else SurfaceContainerHighest)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) SurfaceDim else OnSurfaceVariant,
        )
    }
}

@Composable
private fun RetryActionButton(
    label: String = "Retry",
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) Error.copy(alpha = 0.8f) else SurfaceContainerHighest)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) OnError else OnSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private val inactiveDownloadStatuses = setOf(
    DownloadStatus.QUEUED,
    DownloadStatus.WAITING,
)
private const val SOURCE_MEDIUM_CONFIDENCE_SCORE = 80

internal data class DetailPrimaryActionState(
    val label: String,
    val icon: ImageVector,
    val contentDescription: String,
    val enabled: Boolean,
    val progress: Float? = null,
    val indeterminateProgress: Boolean = false,
)

private fun LibraryItemEntity.primaryPanelAction(
    progress: Float?,
    isStreamResolving: Boolean = false,
): DetailPrimaryActionState =
    DetailPrimaryActionPolicy.resolve(this, progress, isStreamResolving)

internal object DetailPrimaryActionPolicy {
    fun resolve(
        item: LibraryItemEntity,
        progress: Float?,
        isStreamResolving: Boolean = false,
    ): DetailPrimaryActionState {
        val hasLocalFile = item.canOpenLocalMedia()
        val isAudio = item.mediaType == MediaType.AUDIOBOOK
        return when {
            isStreamResolving && isAudio -> DetailPrimaryActionState(
                label = "Starting",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Starting stream",
                enabled = false,
                indeterminateProgress = true,
            )

            hasLocalFile && isAudio -> DetailPrimaryActionState(
                label = "Play",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Play audiobook",
                enabled = true,
            )

            hasLocalFile -> DetailPrimaryActionState(
                label = "Read",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Read book",
                enabled = true,
            )

            item.downloadStatus == DownloadStatus.DOWNLOADING -> DetailPrimaryActionState(
                label = progress?.let { "Downloading\n${it.formatPercent()}" } ?: "Downloading",
                icon = Icons.Filled.Download,
                contentDescription = "Downloading",
                enabled = false,
                progress = progress ?: 0f,
            )

            item.downloadStatus == DownloadStatus.WAITING ||
                item.downloadStatus == DownloadStatus.QUEUED -> DetailPrimaryActionState(
                label = item.downloadStateLabel(progress),
                icon = Icons.Filled.Download,
                contentDescription = "Waiting to download",
                enabled = false,
            )

            // Stream-first: idle audiobooks Play the ranked best match. Download / alternate
            // sources remain available in the Sources list below.
            isAudio -> DetailPrimaryActionState(
                label = "Play",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Play best matching audiobook source",
                enabled = true,
            )

            item.downloadStatus == DownloadStatus.READY -> DetailPrimaryActionState(
                label = "Download",
                icon = Icons.Filled.Download,
                contentDescription = "Download",
                enabled = true,
            )

            item.downloadStatus == DownloadStatus.FAILED -> DetailPrimaryActionState(
                label = "Retry",
                icon = Icons.Filled.Download,
                contentDescription = "Retry download",
                enabled = true,
            )

            !item.isSavedInLibrary() -> DetailPrimaryActionState(
                label = "Download",
                icon = Icons.Filled.Download,
                contentDescription = "Add to library and download",
                enabled = true,
            )

            else -> DetailPrimaryActionState(
                label = "Choose Source\nBelow",
                icon = Icons.Filled.Download,
                contentDescription = "Choose a download source below",
                enabled = false,
            )
        }
    }
}

internal fun LibraryItemEntity.canOpenLocalMedia(): Boolean =
    localFilePath?.takeIf { it.isNotBlank() }?.let { File(it).isFile } == true

private fun LibraryItemEntity.canStartDownloadFromPanel(): Boolean =
    downloadStatus == DownloadStatus.READY && (
        DownloadSourcePolicy.canStartTorBoxDownload(this) ||
            DownloadSourcePolicy.canStartRealDebridDownload(this)
        )

// ── Helpers ──────────────────────────────────────────────────────

private fun formatDuration(ms: Long): String {
    val totalMinutes = ms / 60_000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val mb = bytes / (1024.0 * 1024.0)
    val gb = mb / 1024.0
    return if (gb >= 1.0) {
        String.format(Locale.US, "%.1f GB", gb)
    } else {
        String.format(Locale.US, "%.0f MB", mb)
    }
}

private fun formatSeriesLabel(seriesName: String, seriesNumber: Double?): String =
    if (seriesNumber != null) {
        "$seriesName #${seriesNumber.formatSeriesNumber()}"
    } else {
        seriesName
    }

private fun Float.formatPercent(): String =
    "${(coerceIn(0f, 1f) * 100).toInt()}%"
