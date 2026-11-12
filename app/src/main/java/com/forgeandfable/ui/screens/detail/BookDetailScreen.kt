package com.forgeandfable.ui.screens.detail

import com.forgeandfable.ui.components.DownloadStatusText
import com.forgeandfable.domain.player.showsPauseButton
import com.forgeandfable.domain.player.statusMessage
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.forgeandfable.data.storage.StorageFormatting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.AudibleDescriptionPolicy
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookDeliveryPreferenceResolver
import com.forgeandfable.domain.player.CachedDebridStreamPolicy
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.metadata.ReleaseDateFormat
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeSectionHeader
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.components.MiniPlayerVisibility
import com.forgeandfable.ui.model.isSavedInLibrary
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.WhiteOverlay5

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
    onNavigateToBook: (Long) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playbackState.collectAsStateWithLifecycle()

    LaunchedEffect(itemId) {
        viewModel.loadItem(itemId)
    }

    val scrollState = rememberScrollState()
    val showMiniPlayer = MiniPlayerVisibility.shouldShow(
        isPlaying = playerState.showsPauseButton,
        durationMs = playerState.durationMs,
        hasTitle = playerState.currentTitle.isNotBlank(),
    )
    val washTint by rememberCoverWashColor(uiState.item?.coverUrl)

    // OpenDocument rather than the photo picker: covers are as likely to sit in
    // Downloads or on an SD card as in the gallery. The returned grant is
    // one-shot, so the view model copies the bytes before the dialog closes.
    val artworkPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.pickArtwork(uri) }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        // Sampled from the cover art, behind the header. Sits under the fixed
        // top bar as well as the scrolling hero, so the two never seam.
        CoverAmbientWashBackdrop(
            tint = washTint,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // The top bar is fixed chrome below, outside this column: as the first
        // scrolling row it gets sliced in half once the source list makes the
        // page taller than the viewport.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                // The floating mini-player covers the last rows otherwise.
                .padding(
                    top = DetailTopBarHeight,
                    bottom = if (showMiniPlayer) DetailMiniPlayerClearance else 16.dp,
                ),
        ) {
            if (uiState.isLoading) {
                DetailPlaceholderMessage("Loading…")
            } else {
                val item = uiState.item
                if (item == null) {
                    DetailPlaceholderMessage("Book not found")
                } else {
            val showAlternativeSources = remember(item.id) { mutableStateOf(false) }

            // ── Centred hero ───────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ForgeCoverImage(
                    url = item.coverUrl,
                    fallbackLabel = item.title,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .width(HeroCoverWidth)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceContainer),
                )

                Spacer(Modifier.height(18.dp))

                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 22.sp,
                        lineHeight = 29.sp,
                    ),
                    color = OnSurface,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = item.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onNavigateToAuthor(item.author) }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                if (item.narrator.isNotBlank()) {
                    // "Narrated by" stays muted and only the name carries the
                    // link colour, so the row reads as quietly as the mockup
                    // without dropping the tap affordance.
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                onNavigateToNarrator(item.narrator.split(',').first().trim())
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Narrated by ",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant,
                        )
                        Text(
                            text = item.narrator,
                            style = MaterialTheme.typography.bodySmall,
                            color = Primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (item.seriesName.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = formatSeriesLabel(item.seriesName, item.seriesNumber),
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(Modifier.height(12.dp))

                // ── Metadata chips ─────────────────────────────
                // Wraps rather than scrolls: seven chips never fit one phone
                // row, and an off-screen chip reads as clipping.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val chips = buildList {
                        add(item.format.name)
                        item.language.takeIf(String::isNotBlank)?.let(::add)
                        item.edition.takeIf(String::isNotBlank)?.let(::add)
                        // Shown at whatever precision is known, so a year-only
                        // date reads as "1979" rather than an invented 1 January.
                        ReleaseDateFormat.display(item.releaseDate)?.let(::add)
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

                // ── Primary action + demoted secondaries ───────
                BookDetailActionRow(
                    item = item,
                    downloadProgress = uiState.downloadProgress,
                    readingProgress = uiState.readingProgress,
                    isCompleted = uiState.isCompleted,
                    isSavingMetadata = uiState.isSavingMetadata,
                    isStreamResolving = uiState.streamResolvingSourceId != null,
                    noSourcesConfigured = uiState.noSourcesConfigured,
                    onLibraryClick = viewModel::saveToLibrary,
                    onSetUpSourceClick = onNavigateToSources,
                    onPrimaryClick = {
                        when {
                            uiState.streamResolvingSourceId != null -> Unit

                            item.canOpenLocalMedia() && item.mediaType == MediaType.AUDIOBOOK ->
                                viewModel.streamRecommended()

                            item.canOpenLocalMedia() ->
                                onNavigateToReader(item.id.takeIf { it > 0 } ?: itemId)

                            item.downloadStatus == DownloadStatus.PAUSED ->
                                viewModel.addSource(item)

                            item.mediaType == MediaType.AUDIOBOOK ->
                                viewModel.streamRecommended()

                            item.downloadStatus == DownloadStatus.FAILED ->
                                viewModel.retryPendingDownload()

                            item.canStartDownloadFromPanel() || item.canDownloadAgain() ->
                                viewModel.addSource(item)

                            !item.isSavedInLibrary() ->
                                viewModel.saveToLibrary()
                        }
                    },
                    onEditClick = viewModel::openMetadataEditor,
                )

                // Feedback for the action above sits right under it, so a
                // failed Play is seen without scrolling to the source list.
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                ) {
                    if (uiState.streamResolvingSourceId != null) {
                        val elapsed by androidx.compose.runtime.produceState(0L, uiState.streamResolvingSourceId) {
                            val start = android.os.SystemClock.elapsedRealtime()
                            while (true) {
                                value = (android.os.SystemClock.elapsedRealtime() - start) / 1_000L
                                kotlinx.coroutines.delay(1_000L)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Preparing stream · ${elapsed}s elapsed", style = MaterialTheme.typography.bodySmall)
                        androidx.compose.material3.TextButton(onClick = viewModel::cancelStreamPreparation) { Text("Cancel preparation") }
                    }
                    uiState.item?.takeIf { it.downloadStatus != DownloadStatus.NONE }?.let { stored ->
                        Spacer(Modifier.height(8.dp))
                        DownloadStatusText(stored)
                    }
                    DetailSecondaryActions(
                        showPlayNext = item.mediaType == MediaType.AUDIOBOOK && item.isSavedInLibrary() &&
                            playerState.libraryItemId != item.id,
                        isPlayNextPick = uiState.isPlayNextPick,
                        removableDownloadBytes = uiState.removableDownloadBytes,
                        isRemovingDownload = uiState.isRemovingDownload,
                        onTogglePlayNext = viewModel::togglePlayNext,
                        onRemoveDownload = viewModel::requestRemoveDownload,
                    )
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
            }

            Spacer(Modifier.height(26.dp))

            // ── Synopsis ───────────────────────────────────────
            AudibleDescriptionPolicy.displayableSynopsis(item.description)?.let { synopsis ->
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    ForgeSectionHeader(title = "Synopsis")
                    ExpandableSynopsis(synopsis = synopsis)
                }
                Spacer(Modifier.height(24.dp))
            }

            // ── Other editions ─────────────────────────────────
            // Only meaningful once the book is a real library row, since a link
            // is one row pointing at another.
            if (item.isSavedInLibrary()) {
                EditionsSection(
                    linkedEditions = uiState.linkedEditions,
                    onOpenEdition = onNavigateToBook,
                    onUnlink = viewModel::unlinkEdition,
                    onLinkClick = viewModel::openEditionPicker,
                )
                Spacer(Modifier.height(24.dp))
            }

            // ── Sources Section ────────────────────────────────
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                ForgeSectionHeader(
                    title = "Sources",
                    actionLabel = "Manage",
                    onAction = onNavigateToSources,
                )

                val settledSource = uiState.settledSource
                val hasSourceItems = uiState.sources.any { it.items.isNotEmpty() }
                val failedSourceCount = uiState.sources.count { it.error != null }
                val searchStatus = SourceSearchProgress.statusLine(uiState.sources)

                if (settledSource != null) {
                    // Kept even with no source list, so a stream-only book can still
                    // be switched off "download first" when playback asks for a file.
                    if (item.mediaType == MediaType.AUDIOBOOK) {
                        DeliveryPreferenceSelector(
                            globalPreference = uiState.globalDeliveryPreference,
                            override = uiState.deliveryOverride,
                            onSelect = viewModel::setDeliveryOverride,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        when (settledSource) {
                            SettledSourceReason.LOCAL_COPY ->
                                "Playing your downloaded copy. Sources weren't searched."
                            SettledSourceReason.CHOSEN_STREAM ->
                                "Using the source you already started. Sources weren't searched."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    ActionButton(
                        label = "Find Other Sources",
                        enabled = true,
                        onClick = viewModel::findOtherSources,
                    )
                } else if (uiState.sources.isEmpty() && uiState.sourcesLoading) {
                    Text(
                        "Searching sources…",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                } else if (uiState.sources.isEmpty()) {
                    Text(
                        "No sources configured. Add a custom API source in the Sources tab.",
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
                    searchStatus?.let { status ->
                        Text(
                            status,
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    if (failedSourceCount > 0 && !uiState.sourcesLoading) {
                        SourceFailureSummary(
                            failedCount = failedSourceCount,
                            allFailed = !hasSourceItems,
                            onRetry = viewModel::retrySourceSearch,
                            onManageSources = onNavigateToSources,
                        )
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
                }
            }
        }

        // Fixed chrome. Scrimmed rather than opaque so the wash still reads
        // behind it, while scrolled content fades out instead of colliding
        // with the back button.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Background.copy(alpha = 0.72f), Color.Transparent),
                    ),
                )
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            DetailCircleIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onNavigateBack,
            )
        }

        if (showMiniPlayer) {
            val playbackProgress = PlaybackUx.progressMetrics(playerState)
            val currentChapterLabel = PlaybackUx.displayCurrentChapterLabel(playerState)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            ) {
                MiniPlayer(
                    title = playerState.currentTitle.ifBlank { "Nothing playing" },
                    subtitle = currentChapterLabel.ifBlank { playerState.currentAuthor },
                    progressFraction = playbackProgress.chapterProgressFraction,
                    trailingSubtitle = PlaybackUx.compactRemainingLabel(playbackProgress.bookRemainingMs),
                    isPlaying = playerState.showsPauseButton,
                    statusMessage = playerState.statusMessage,
                    coverUrl = playerState.coverUrl,
                    onPlayPauseClick = viewModel::togglePlayPause,
                    rewindSeconds = playerState.rewindSeconds,
                    forwardSeconds = playerState.forwardSeconds,
                    onReplayClick = { viewModel.seekBy(-playerState.rewindSeconds * 1_000L) },
                    onForwardClick = { viewModel.seekBy(playerState.forwardSeconds * 1_000L) },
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
                artworkCandidates = uiState.artworkCandidates,
                isImportingArtwork = uiState.isImportingArtwork,
                onPickArtwork = { artworkPicker.launch(arrayOf("image/*")) },
                onFormChange = viewModel::updateMetadataDraft,
                onDismiss = viewModel::dismissMetadataEditor,
                onSave = viewModel::saveMetadata,
            )
        }

        if (uiState.showRemoveDownloadConfirmation) {
            val size = uiState.removableDownloadBytes?.let(StorageFormatting::formatFileSize).orEmpty()
            AlertDialog(
                onDismissRequest = viewModel::dismissRemoveDownload,
                title = { Text("Remove download?") },
                text = {
                    Text(
                        "Frees $size on this device. The book stays in your library with its " +
                            "progress, bookmarks and highlights, and you can stream or download it again.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::confirmRemoveDownload) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissRemoveDownload) { Text("Cancel") }
                },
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

        if (uiState.isEditionPickerOpen) {
            EditionPickerDialog(
                candidates = uiState.editionCandidates,
                onSelect = viewModel::linkEdition,
                onDismiss = viewModel::dismissEditionPicker,
            )
        }
    }
}

// ── Sub-composables ─────────────────────────────────────────────

/** 44dp button plus the 4dp padding either side of the fixed bar. */
private val DetailTopBarHeight = 52.dp

// Mini-player card height plus its 16dp gap, so the last row clears it.
private val DetailMiniPlayerClearance = 112.dp

/** Hero cover width; the mockup's 150dp on a 390dp frame. */
private val HeroCoverWidth = 156.dp

/** Height of the sampled wash band behind the header. */
private val WashHeight = 330.dp

@Composable
private fun CoverAmbientWashBackdrop(
    tint: Color?,
    modifier: Modifier = Modifier,
) {
    // Gold underlay is always drawn: it is the fallback for covers with no
    // usable hue, and it warms the sampled tint for the ones that have.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(WashHeight)
            .background(
                Brush.verticalGradient(
                    0f to Primary.copy(alpha = 0.10f),
                    0.7f to Color.Transparent,
                ),
            )
            .drawBehind {
                if (tint == null) return@drawBehind
                // Centred behind the top of the cover rather than at the very
                // top of the band, which is where the bloom actually reads.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(tint.copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * WashCenterFractionY),
                        radius = size.width * WashRadiusFraction,
                    ),
                )
            },
    )
}

private const val WashCenterFractionY = 0.24f
private const val WashRadiusFraction = 0.72f

@Composable
private fun DetailPlaceholderMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(message, color = OnSurfaceVariant)
    }
}

@Composable
private fun DetailCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceContainerHigh.copy(alpha = 0.7f))
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(22.dp))
            .clickable(onClickLabel = contentDescription, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = OnSurface, modifier = Modifier.size(19.dp))
    }
}

/**
 * One gold gradient primary action with the secondaries demoted to square icon
 * buttons beside it. The actions themselves are unchanged — same
 * [DetailPrimaryActionPolicy] state, same library and metadata callbacks.
 */
@Composable
private fun BookDetailActionRow(
    item: LibraryItemEntity,
    downloadProgress: Float?,
    readingProgress: Float?,
    isCompleted: Boolean,
    isSavingMetadata: Boolean,
    isStreamResolving: Boolean,
    noSourcesConfigured: Boolean,
    onLibraryClick: () -> Unit,
    onPrimaryClick: () -> Unit,
    onSetUpSourceClick: () -> Unit,
    onEditClick: () -> Unit,
) {
    val primaryState = DetailPrimaryActionPolicy.resolve(
        item = item,
        progress = downloadProgress,
        isStreamResolving = isStreamResolving,
        noSourcesConfigured = noSourcesConfigured,
    )
    val isInLibrary = item.isSavedInLibrary()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PrimaryActionButton(
            state = primaryState,
            label = DetailPrimaryActionLabel.compose(
                state = primaryState,
                readingProgress = readingProgress,
                isCompleted = isCompleted,
            ),
            onClick = if (primaryState.opensSources) onSetUpSourceClick else onPrimaryClick,
            modifier = Modifier.weight(1f),
        )
        SquareIconButton(
            icon = Icons.AutoMirrored.Filled.LibraryBooks,
            contentDescription = if (isInLibrary) "Already in your library" else "Add to library",
            enabled = !isInLibrary,
            onClick = onLibraryClick,
        )
        SquareIconButton(
            icon = Icons.Filled.Edit,
            contentDescription = if (isSavingMetadata) "Saving metadata" else "Edit metadata",
            enabled = !isSavingMetadata,
            onClick = onEditClick,
        )
    }
}

@Composable
private fun PrimaryActionButton(
    state: DetailPrimaryActionState,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .height(54.dp)
            .clip(shape)
            .background(if (state.enabled) Color.Transparent else SurfaceContainerHigh)
            .then(
                if (state.enabled) {
                    Modifier.background(Brush.linearGradient(listOf(PrimaryFixed, PrimaryContainer)))
                } else {
                    Modifier.border(1.dp, WhiteOverlay5, shape)
                },
            )
            .clickable(
                enabled = state.enabled,
                onClickLabel = state.contentDescription,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // A disabled download in flight fills the track instead of drawing the
        // old ring, so the same number is still on screen.
        state.progress?.takeIf { !state.enabled }?.let { progress ->
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .align(Alignment.CenterStart)
                    .background(Primary.copy(alpha = 0.28f)),
            )
        }

        val contentColor = if (state.enabled) OnPrimary else OnSurfaceVariant
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.padding(horizontal = 14.dp),
        ) {
            if (state.indeterminateProgress) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = contentColor,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = state.icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SquareIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(shape)
            .background(SurfaceContainerHigh)
            .border(1.dp, WhiteOverlay5, shape)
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
            tint = if (enabled) Primary else OnSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Collapsed synopsis with a More affordance. The affordance only appears when
 * the text actually overflows, so short blurbs don't grow a dead control.
 */
/**
 * The other editions of this work, and how far each one has got.
 *
 * Linked editions share a position, so this doubles as the hand-off: tapping one
 * opens it already sitting at the equivalent point in the other format.
 */


@Composable
private fun ExpandableSynopsis(synopsis: String) {
    var expanded by rememberSaveable(synopsis) { mutableStateOf(false) }
    var overflows by remember(synopsis) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = synopsis,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
            color = OnSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_SYNOPSIS_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> if (!expanded) overflows = result.hasVisualOverflow },
        )
        if (overflows) {
            Text(
                text = if (expanded) "Less" else "More",
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
    }
}

private const val COLLAPSED_SYNOPSIS_LINES = 4

/**
 * Decorates the resolved primary action with saved position.
 *
 * Only the resumable actions (play / read) take the percentage; a download or a
 * retry keeps its own wording, and a book that is finished or not yet started
 * has no position worth quoting.
 */
internal object DetailPrimaryActionLabel {
    fun compose(
        state: DetailPrimaryActionState,
        readingProgress: Float?,
        isCompleted: Boolean,
    ): String {
        if (!state.resumable || isCompleted) return state.label
        val percent = readingProgress
            ?.takeIf { it > 0f }
            ?.let { (it.coerceIn(0f, 1f) * 100).toInt() }
            ?.takeIf { it in 1..99 }
            ?: return state.label
        return "Resume · $percent%"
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

/** Metadata pill, matching the chip treatment from the Home and Player passes
 *  at the mockup's smaller detail-screen size. */
@Composable
private fun MetadataChip(label: String) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceContainerHigh)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(14.dp))
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

