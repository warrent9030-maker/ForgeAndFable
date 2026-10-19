package com.forgeandfable.ui.screens.detail

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import com.forgeandfable.ui.components.DownloadStatusText
import com.forgeandfable.domain.player.statusMessage

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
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
import androidx.compose.ui.text.input.KeyboardType
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.AudibleDescriptionPolicy
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.DebridCacheAvailability
import com.forgeandfable.domain.player.DebridCacheState
import com.forgeandfable.domain.player.AudiobookDeliveryPreferenceResolver
import com.forgeandfable.domain.player.CachedDebridStreamPolicy
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.metadata.ArtworkCandidate
import com.forgeandfable.domain.metadata.ArtworkCandidates
import com.forgeandfable.domain.metadata.ArtworkOrigin
import com.forgeandfable.domain.metadata.ReleaseDateFormat
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeSectionHeader
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.components.MiniPlayerVisibility
import com.forgeandfable.ui.model.downloadStateLabel
import com.forgeandfable.ui.model.isSavedInLibrary
import com.forgeandfable.ui.model.libraryActionLabel
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnError
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Outline
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.Warning
import com.forgeandfable.ui.theme.WhiteOverlay5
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
    onNavigateToBook: (Long) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playbackState.collectAsStateWithLifecycle()

    LaunchedEffect(itemId) {
        viewModel.loadItem(itemId)
    }

    val scrollState = rememberScrollState()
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
                .padding(top = DetailTopBarHeight, bottom = 96.dp),
        ) {
            if (uiState.isLoading) {
                DetailPlaceholderMessage("Loading…")
            } else {
                val item = uiState.item
                if (item == null) {
                    DetailPlaceholderMessage("Book not found")
                } else {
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
                    onLibraryClick = viewModel::saveToLibrary,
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

                            item.canStartDownloadFromPanel() ->
                                viewModel.addSource(item)

                            !item.isSavedInLibrary() ->
                                viewModel.saveToLibrary()
                        }
                    },
                    onEditClick = viewModel::openMetadataEditor,
                )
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
                val showAlternativeSources = remember(item.id) { mutableStateOf(false) }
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
                    OutlinedTextField(
                        value = uiState.sourceQuery,
                        onValueChange = viewModel::setSourceQuery,
                        label = { Text("Source search query") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { viewModel.retrySourceSearch() }),
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = viewModel::retrySourceSearch) { Text("Retry search") }
                    val recommendation = SourceRecommendationPolicy.recommend(
                        target = uiState.item,
                        sources = uiState.sources,
                        torBoxEnabled = uiState.torBoxEnabled,
                        realDebridEnabled = uiState.realDebridEnabled,
                        cacheAvailability = uiState.cacheAvailability,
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
                            cacheAvailability = uiState.cacheAvailability,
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
                                cacheAvailability = uiState.cacheAvailability,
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
                if (uiState.streamResolvingSourceId != null) {
                    val elapsed by androidx.compose.runtime.produceState(0L, uiState.streamResolvingSourceId) {
                        val start = android.os.SystemClock.elapsedRealtime()
                        while (true) {
                            value = (android.os.SystemClock.elapsedRealtime() - start) / 1_000L
                            kotlinx.coroutines.delay(1_000L)
                        }
                    }
                    Text("Preparing stream · ${elapsed}s elapsed", style = MaterialTheme.typography.bodySmall)
                    androidx.compose.material3.TextButton(onClick = viewModel::cancelStreamPreparation) { Text("Cancel preparation") }
                }
                uiState.item?.takeIf { it.downloadStatus != DownloadStatus.NONE }?.let { stored ->
                    Spacer(Modifier.height(8.dp))
                    DownloadStatusText(stored)
                }
                uiState.sourceActionMessage?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    DownloadProgressStatus(
                        message = message,
                        progress = uiState.downloadProgress,
                        startedAt = uiState.streamPrepareStartedAt,
                    )
                    if (uiState.canCancelStreamResolution) {
                        TextButton(onClick = viewModel::cancelStreamResolution) {
                            Text("Cancel")
                        }
                    }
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

        if (MiniPlayerVisibility.shouldShow(
                isPlaying = playerState.playWhenReady,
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
                    isPlaying = playerState.playWhenReady,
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
    onLibraryClick: () -> Unit,
    onPrimaryClick: () -> Unit,
    onEditClick: () -> Unit,
) {
    val primaryState = item.primaryPanelAction(downloadProgress, isStreamResolving)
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
            onClick = onPrimaryClick,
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
private fun EditionsSection(
    linkedEditions: List<LinkedEdition>,
    onOpenEdition: (Long) -> Unit,
    onUnlink: (Long) -> Unit,
    onLinkClick: () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        ForgeSectionHeader(
            title = "Other editions",
            actionLabel = if (linkedEditions.isEmpty()) "Link" else null,
            onAction = if (linkedEditions.isEmpty()) onLinkClick else null,
        )
        if (linkedEditions.isEmpty()) {
            Text(
                "Link the ebook or audiobook edition of this title to keep your place " +
                    "in both — switching format resumes at the equivalent point.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant.copy(alpha = 0.6f),
            )
        } else {
            linkedEditions.forEach { edition ->
                LinkedEditionRow(
                    edition = edition,
                    onOpen = { onOpenEdition(edition.item.id) },
                    onUnlink = { onUnlink(edition.item.id) },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun LinkedEditionRow(
    edition: LinkedEdition,
    onOpen: () -> Unit,
    onUnlink: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = edition.item.coverUrl,
            fallbackLabel = edition.item.title,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .width(40.dp)
                .aspectRatio(2f / 3f),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when (edition.item.mediaType) {
                    MediaType.AUDIOBOOK -> "Audiobook edition"
                    MediaType.EBOOK -> "Ebook edition"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = OnSurface,
            )
            Text(
                text = if (edition.progress > 0f) {
                    "${edition.progress.formatPercent()} in · ${edition.item.title}"
                } else {
                    edition.item.title
                },
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onUnlink) { Text("Unlink") }
    }
}

@Composable
private fun EditionPickerDialog(
    candidates: List<LibraryItemEntity>,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link an edition") },
        text = {
            if (candidates.isEmpty()) {
                Text(
                    "No unlinked books of the other format are in your library yet. " +
                        "Add the ebook or audiobook edition first, then link it here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            } else {
                // Ordered by the repository so likely title matches come first;
                // the rest stay reachable because our title matching is crude.
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    candidates.forEach { candidate ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { onSelect(candidate.id) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            Text(
                                text = candidate.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    candidate.author.takeIf { it.isNotBlank() },
                                    when (candidate.mediaType) {
                                        MediaType.AUDIOBOOK -> "Audiobook"
                                        MediaType.EBOOK -> "Ebook"
                                    },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = OnSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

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
    startedAt: Long? = null,
) {
    // A provider caching a torrent reports no percentage, so without a ticking
    // elapsed time the same sentence sat there unchanged for minutes and read
    // as hung rather than working.
    val elapsedLabel = startedAt?.let { start ->
        val elapsed = remember { mutableLongStateOf(0L) }
        LaunchedEffect(start) {
            while (true) {
                elapsed.longValue = (System.currentTimeMillis() - start).coerceAtLeast(0L)
                delay(1_000L)
            }
        }
        formatElapsed(elapsed.longValue)
    }
    Column {
        Text(
            listOfNotNull(
                message,
                progress?.formatPercent(),
                elapsedLabel,
            ).joinToString(" • "),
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

private fun formatElapsed(elapsedMs: Long): String {
    val totalSeconds = elapsedMs / 1_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return if (minutes > 0L) "${minutes}m ${seconds}s elapsed" else "${seconds}s elapsed"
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

@Composable
private fun MetadataEditDialog(
    form: MetadataEditForm,
    error: String?,
    isSaving: Boolean,
    artworkCandidates: List<ArtworkCandidate>,
    isImportingArtwork: Boolean,
    onPickArtwork: () -> Unit,
    onFormChange: (MetadataEditForm) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Metadata") },
        text = {
            // The form is taller than a dialog on most phones, so it scrolls
            // inside the dialog rather than pushing the buttons off screen.
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                ArtworkPicker(
                    selectedUrl = form.coverUrl,
                    candidates = artworkCandidates,
                    enabled = !isSaving,
                    isImporting = isImportingArtwork,
                    onSelect = { onFormChange(form.copy(coverUrl = it)) },
                    onPickFile = onPickArtwork,
                )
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
                OutlinedTextField(
                    value = form.releaseDate,
                    onValueChange = { onFormChange(form.copy(releaseDate = it)) },
                    label = { Text("Release date") },
                    placeholder = { Text("2019, 2019-03, or 2019-03-14") },
                    supportingText = {
                        Text("A year alone is fine when that is all you know.")
                    },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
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

/**
 * Cover selection: the artwork already known for this book as a strip of
 * thumbnails, plus an escape hatch for a pasted URL or an image on the device.
 *
 * The strip is populated from the same provider search the detail screen already
 * runs, so choosing a better cover usually needs one tap and no typing. It fills
 * in as those searches land, which is why an empty strip is not an error state.
 */
@Composable
private fun ArtworkPicker(
    selectedUrl: String,
    candidates: List<ArtworkCandidate>,
    enabled: Boolean,
    isImporting: Boolean,
    onSelect: (String) -> Unit,
    onPickFile: () -> Unit,
) {
    val isLocalSelection = ArtworkCandidates.isLocal(selectedUrl)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Artwork",
            style = MaterialTheme.typography.labelLarge,
            color = OnSurfaceVariant,
        )

        if (candidates.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                candidates.forEach { candidate ->
                    ArtworkThumbnail(
                        candidate = candidate,
                        isSelected = candidate.url == selectedUrl,
                        enabled = enabled,
                        onClick = { onSelect(candidate.url) },
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onPickFile, enabled = enabled && !isImporting) {
                Text(if (isImporting) "Importing…" else "Choose image…")
            }
            if (selectedUrl.isNotBlank()) {
                TextButton(onClick = { onSelect("") }, enabled = enabled) {
                    Text("Remove")
                }
            }
        }

        if (isLocalSelection) {
            Text(
                text = "Using an image from this device. It stays on this device — " +
                    "backups keep the metadata but not the picture.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        } else {
            OutlinedTextField(
                value = selectedUrl,
                onValueChange = onSelect,
                label = { Text("Cover image URL") },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ArtworkThumbnail(
    candidate: ArtworkCandidate,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ForgeCoverImage(
            url = candidate.url,
            fallbackLabel = candidate.label.orEmpty(),
            shape = shape,
            modifier = Modifier
                .size(width = 56.dp, height = 84.dp)
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) Primary else Outline,
                    shape = shape,
                )
                .clickable(enabled = enabled, onClick = onClick),
        )
        Text(
            text = when (candidate.origin) {
                ArtworkOrigin.CURRENT -> "Current"
                ArtworkOrigin.LOCAL_FILE -> "This device"
                ArtworkOrigin.CUSTOM_URL -> "Custom"
                ArtworkOrigin.PROVIDER -> candidate.label.orEmpty()
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) Primary else OnSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(56.dp),
            textAlign = TextAlign.Center,
        )
    }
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
        Spacer(Modifier.height(6.dp))
        Box {
            // Same menu and same callback as before, wearing the chip treatment
            // the Home and Player passes established.
            Row(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(if (override != null) Primary.copy(alpha = 0.14f) else SurfaceContainerHigh)
                    .border(
                        1.dp,
                        if (override != null) Primary.copy(alpha = 0.45f) else WhiteOverlay5,
                        RoundedCornerShape(17.dp),
                    )
                    .clickable(role = Role.Button) { expanded = true }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (override != null) Primary else OnSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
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
            Spacer(Modifier.height(4.dp))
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
    cacheAvailability: DebridCacheAvailability,
    onStream: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
) {
    // Dedupe upstream results before any display logic. Custom scraper providers
    // (Forge & Fable Best Search in particular) return up to 500 results per
    // query, often with the same book indexed under several slightly-different
    // titles, casings, or source labels. Without deduplication users see 5+
    // near-identical rows.
    // Ranked here as well as in the ViewModel: the live cache probe lands after the
    // search, and a copy it reports as cached should take the top slot when it does.
    val dedupedItems = remember(source.items, excludedCandidate, target, cacheAvailability, torBoxEnabled, realDebridEnabled) {
        val visible = SourceResultDeduper.dedupe(source.items).filterNot { item ->
            excludedCandidate?.let { item.matchesSource(it) } == true
        }
        target?.let {
            SourceTrustMapper.rank(it, visible, torBoxEnabled, realDebridEnabled, cacheAvailability)
        } ?: visible
    }
    if (!SourceSearchProgress.shouldShowCard(source, visibleItemCount = dedupedItems.size)) return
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
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(16.dp))
            .padding(14.dp),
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
            if (source.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Primary,
                )
            } else {
                Text(
                    text = if (source.error != null) "Error" else "${dedupedItems.size} results",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (source.error != null) Error else Primary,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                )
            }
        }

        if (source.isLoading) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Searching…",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        } else if (source.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = SourceErrorPresenter.safePrimaryMessage(raw = source.error, fallback = source.error),
                style = MaterialTheme.typography.bodySmall,
                color = Error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (source.usedFallback) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "No exact matches; showing broader title matches.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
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
                cacheAvailability = cacheAvailability,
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
                cacheAvailability = cacheAvailability,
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
    cacheAvailability: DebridCacheAvailability,
    onStreamRecommended: () -> Unit,
    onStreamExact: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
) {
    // Gold-bordered rather than gold-filled: the fill competed with the primary
    // action once that became a gradient.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, Primary.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Text(
            text = "SUGGESTED MATCH",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
            color = Primary,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${recommendation.confidence} • ${recommendation.source.scraperName}",
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Ranked using metadata and availability. ${recommendation.summary}",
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
            cacheAvailability = cacheAvailability,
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
    cacheAvailability: DebridCacheAvailability,
    onStream: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
    onPrimaryStream: (() -> Unit)? = null,
) {
    val trustScore = target?.let { SourceTrustMapper.score(it, item) }
    val trustLabel = trustScore?.let(SourceTrustMapper::confidenceLabel) ?: "Source available"
    val trustWarning = trustScore
        ?.takeIf { it < SOURCE_MEDIUM_CONFIDENCE_SCORE }
        ?.let { "Check the title and author before downloading." }

    Spacer(Modifier.height(9.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(SurfaceContainerHigh)
            .padding(13.dp),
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
            CacheStateLabel(
                state = cacheAvailability.stateFor(item, torBoxEnabled, realDebridEnabled),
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

/**
 * Says whether the provider already holds this torrent.
 *
 * Shown for every state including "not cached", which used to be filtered out
 * of the recommendation summary — so an uncached pick looked identical to an
 * instant one right up until the user tapped it and waited several minutes.
 *
 * Unknown is styled as its own muted state rather than borrowing the cached
 * treatment: a source nobody has answered for must not read as ready to go.
 */
@Composable
private fun CacheStateLabel(state: DebridCacheState) {
    val label = state.label ?: return
    val color = when (state) {
        DebridCacheState.CACHED -> Primary
        DebridCacheState.NOT_CACHED -> Warning
        DebridCacheState.UNKNOWN -> OnSurfaceVariant
        DebridCacheState.NOT_APPLICABLE -> OnSurfaceVariant
    }
    Spacer(Modifier.height(3.dp))
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        fontWeight = if (state == DebridCacheState.CACHED) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Confidence reads as a coloured dot and label, with the download state trailing
 * it in the muted tone. The colours are the existing ones — gold, amber, red.
 */
@Composable
private fun SourceTrustLabels(
    trustLabel: String,
    stateLabel: String,
) {
    val trustColor = when (trustLabel) {
        "High match confidence" -> Primary
        "Medium match confidence" -> Warning
        "Low match confidence" -> Error
        else -> OnSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(trustColor),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = trustLabel,
            style = MaterialTheme.typography.labelSmall,
            color = trustColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = " · $stateLabel",
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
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
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(16.dp))
            .padding(14.dp),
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
    item.fileSize.takeIf { it > 0L }?.let { parts += formatFileSize(it) }
    item.sourceQuality?.displayLabel()?.let { parts += it }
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
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(16.dp))
            .padding(14.dp),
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
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) Primary else SurfaceContainerHighest)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) SurfaceDim else OnSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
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
    /** Play/read actions, which [DetailPrimaryActionLabel] may relabel Resume. */
    val resumable: Boolean = false,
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
                resumable = true,
            )

            hasLocalFile -> DetailPrimaryActionState(
                label = "Read",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Read book",
                enabled = true,
                resumable = true,
            )

            item.downloadStatus == DownloadStatus.DOWNLOADING -> DetailPrimaryActionState(
                label = progress?.let { "Downloading\n${it.formatPercent()}" } ?: "Downloading",
                icon = Icons.Filled.Download,
                contentDescription = "Downloading",
                enabled = false,
                progress = progress ?: 0f,
            )

            item.downloadStatus == DownloadStatus.PAUSED -> DetailPrimaryActionState(
                label = progress?.let { "Resume\n${it.formatPercent()}" } ?: "Resume",
                icon = Icons.Filled.Download,
                contentDescription = "Resume download",
                enabled = true,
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
                resumable = true,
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
