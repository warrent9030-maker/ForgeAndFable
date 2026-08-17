package com.forgeandfable.ui.screens.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.components.ForgeCircleIconButton
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeSectionHeader
import com.forgeandfable.ui.components.BulkActionsToolbar
import com.forgeandfable.ui.components.SelectableItemOverlay
import com.forgeandfable.ui.components.ForgeEmptyState
import com.forgeandfable.ui.model.LibrarySeriesDownloadBadgeKind
import com.forgeandfable.ui.model.LibrarySeriesDownloadBadgeState
import com.forgeandfable.ui.model.isDownloadedToDevice
import com.forgeandfable.ui.model.libraryGridDownloadBadgeLabel
import com.forgeandfable.ui.model.librarySeriesDownloadBadgeState
import com.forgeandfable.ui.screens.onboarding.OnboardingScreen
import com.forgeandfable.ui.screens.kindle.KindleExportBottomSheet
import com.forgeandfable.ui.screens.kindle.KindleExportProgressCard
import com.forgeandfable.domain.export.KindleExportStatus
import com.forgeandfable.domain.model.canSelectAll
import com.forgeandfable.domain.model.isSelected
import com.forgeandfable.domain.model.selectedCount
import com.forgeandfable.domain.model.toggleBook
import com.forgeandfable.domain.model.toggleSeries
import com.forgeandfable.ui.theme.Background
import androidx.activity.compose.BackHandler
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.OnSecondaryContainer
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.OnTertiaryContainer
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SecondaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.SurfaceVariant
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.WhiteOverlay5
import com.forgeandfable.ui.theme.WhiteOverlay10
import com.forgeandfable.ui.theme.TertiaryContainer
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onNavigateToBookDetail: (Long) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToDiscover: () -> Unit,
    onNavigateToSources: () -> Unit,
    onNavigateToPeople: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val haptics = LocalHapticFeedback.current
    var pendingDelete by remember { mutableStateOf<LibraryItemEntity?>(null) }
    var selectedSeries by remember { mutableStateOf<LibrarySeriesShelf?>(null) }
    var showCreateCollectionDialog by remember { mutableStateOf(false) }
    var showManageCollectionsDialog by remember { mutableStateOf(false) }
    var renameCollection by remember { mutableStateOf<CollectionEntity?>(null) }
    var deleteCollection by remember { mutableStateOf<CollectionEntity?>(null) }
    var showAllInProgress by remember { mutableStateOf(false) }
    // UI UX Batch 8: 4-tab segmented control. Each tab is single-purpose
    // and gets the full viewport. No more 'All' aggregator tab — every tab
    // is specialised, so there's no cluttered combo view anywhere.
    var selectedTab by rememberSaveable {
        mutableStateOf(LibraryTab.Grid.name)
    }
    val selectedLibraryTab = runCatching { LibraryTab.valueOf(selectedTab) }
        .getOrDefault(LibraryTab.Grid)
    val selectionState = uiState.selectionState
    val selectedCount = selectionState.selectedCount(uiState.libraryEntries)
    val isSelectionActive = selectionState.isActive

    // Intercept back press to exit selection mode first
    BackHandler(enabled = isSelectionActive) {
        viewModel.exitSelectionMode()
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        viewModel.importFiles(uris)
    }
    // UI UX Batch 10: SAF folder picker for the bulk "Save to device"
    // action. User picks a destination folder; the launcher returns its
    // tree URI and we hand it to the ViewModel to copy selected files
    // there. Cancel (uri == null) is a no-op.
    val exportTreeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.exportSelectedToTreeUri(treeUri)
        } else {
            viewModel.dismissDeviceExport()
        }
    }
    // UI UX Batch 10 + Audit fix B9: keyed off the monotonic trigger counter
    // (not the Set itself) so that rotation doesn't re-fire the picker.
    // Repeated taps with the same selection still re-fire because the
    // counter increments.
    LaunchedEffect(uiState.pendingDeviceExportTrigger) {
        if (uiState.pendingDeviceExport != null) {
            exportTreeLauncher.launch(null)
        }
    }
    val launchImportPicker = {
        importLauncher.launch(
            arrayOf(
                "application/epub+zip",
                "application/pdf",
                "audio/*",
                "application/octet-stream",
            ),
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing && !isSelectionActive,
            onRefresh = { if (!isSelectionActive) viewModel.refresh() },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize(),
            ) {
            // Serif screen title with the circular chrome buttons, replacing
            // the shared bar's uppercase treatment. The author/narrator browser
            // moves up here from a text link buried above the content.
            LibraryHeader(
                onSearchClick = onNavigateToSearch,
                onPeopleClick = onNavigateToPeople,
                onSettingsClick = onNavigateToSettings,
            )

            // Tabs: Browse / Reading / Shelves / Inbox — Home overview lives
            // on the dedicated Home bottom-nav destination.
            if (!isSelectionActive) {
                LibrarySegmentedTabs(
                    selected = selectedLibraryTab,
                    onSelect = { selectedTab = it.name },
                    gridCount = uiState.items.size,
                    continueCount = uiState.inProgressItems.size,
                    shelfCount = uiState.collections.size,
                    inboxCount = if (uiState.torBoxInboxEnabled) uiState.torBoxInboxItems.size else 0,
                )
                Spacer(Modifier.height(8.dp))
            }

            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Loading library…", color = OnSurfaceVariant)
                }
                return@Column
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .then(
                        if (isSelectionActive) {
                            Modifier.pointerInput(Unit) {
                                detectTapGestures(onTap = { viewModel.exitSelectionMode() })
                            }
                        } else Modifier
                    ),
            ) {
                Spacer(Modifier.height(6.dp))

                // ── Continue Reading (horizontal row) ──────────
                if (selectedLibraryTab == LibraryTab.Reading &&
                    uiState.inProgressItems.isNotEmpty()) {
                    // The gold eyebrow becomes the shared serif section header.
                    // Batch 6 dropped the old headline because three stacked
                    // serif titles read as a table of contents; with the tabs
                    // now carrying the counts there is only one per tab.
                    ForgeSectionHeader(title = "Continue reading")

                    val inProgress = uiState.inProgressItems
                    val visibleInProgress = if (showAllInProgress) inProgress else inProgress.take(4)
                    visibleInProgress.forEach { wp ->
                        ContinueReadingRow(
                            item = wp.item,
                            progress = wp.progress?.progress ?: 0.0,
                            isStarting = uiState.streamStartingItemId == wp.item.id,
                            onClick = {
                                if (uiState.streamStartingItemId == null) {
                                    viewModel.playItem(wp.item)
                                }
                            },
                            onRemove = { pendingDelete = wp.item },
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    if (inProgress.size > 4) {
                        Text(
                            text = if (showAllInProgress) {
                                "Show less"
                            } else {
                                "See all ${inProgress.size}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = Primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showAllInProgress = !showAllInProgress }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                        )
                    }

                    Spacer(Modifier.height(24.dp))
                }

                if (selectedLibraryTab == LibraryTab.Shelves) {
                    CollectionsSection(
                        shelves = uiState.collectionShelves,
                        collections = uiState.collections,
                        expandedCollectionId = uiState.expandedCollectionId,
                        onToggleExpanded = viewModel::toggleCollectionExpanded,
                        onManage = { showManageCollectionsDialog = true },
                        onCreate = { showCreateCollectionDialog = true },
                        onItemClick = { item -> viewModel.onItemTap(item, onNavigateToBookDetail) },
                        onRemoveFromCollection = viewModel::removeItemFromCollection,
                    )
                }

                // ── My Library Grid ───────────────────────────
                // UI UX Batch 8: only render on Grid tab (the canonical
                // browse view). Reading/Shelves/Inbox tabs each get
                // their own specialised content; no aggregator view.
                if (selectedLibraryTab == LibraryTab.Grid) {
                    ForgeSectionHeader(title = "All titles")
                Text(
                    uiState.librarySummaryLabel(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = uiState.librarySearchQuery,
                    onValueChange = { viewModel.onLibrarySearchQueryChanged(it) },
                    placeholder = {
                        Text(
                            "Search by title, author, or filename…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurfaceVariant.copy(alpha = 0.5f),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = OnSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = {
                        if (uiState.librarySearchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.clearLibrarySearch() }) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = "Clear search",
                                    tint = OnSurfaceVariant,
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SurfaceContainerLow,
                        unfocusedContainerColor = SurfaceContainerLow,
                        focusedBorderColor = Primary.copy(alpha = 0.45f),
                        unfocusedBorderColor = WhiteOverlay5,
                        cursorColor = Primary,
                    ),
                )

                Spacer(Modifier.height(12.dp))

                LibraryFinishedFilterRow(
                    selected = uiState.finishedFilter,
                    onSelect = viewModel::setFinishedFilter,
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Same picker, wearing the brass gradient the restyle uses
                    // for primary actions everywhere else.
                    Button(
                        onClick = launchImportPicker,
                        enabled = !uiState.isImporting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = OnPrimary,
                            disabledContainerColor = SurfaceContainerHigh,
                            disabledContentColor = OnSurfaceVariant,
                        ),
                        elevation = null,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .then(
                                if (uiState.isImporting) {
                                    Modifier
                                } else {
                                    Modifier.background(
                                        Brush.linearGradient(listOf(PrimaryFixed, PrimaryContainer)),
                                    )
                                },
                            ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Import Files",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                ImportStatus(
                    uiState = uiState,
                    onDismiss = viewModel::clearImportSummary,
                )

                Spacer(Modifier.height(12.dp))

                if (uiState.libraryEntries.isEmpty()) {
                    if (uiState.librarySearchQuery.trim().length >= 2) {
                        ForgeEmptyState(
                            icon = Icons.Filled.SearchOff,
                            title = "No results found",
                            subtitle = "No items match \"${uiState.librarySearchQuery.trim()}\".",
                        )
                    } else {
                        OnboardingScreen(
                            onImportFiles = launchImportPicker,
                            onAddDebridToken = onNavigateToSettings,
                            onBrowseDiscover = onNavigateToDiscover,
                            onAddSource = onNavigateToSources,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                } else {
                    // 3-column lazy grid with selection support. The fixed
                    // viewport keeps this nested scroller bounded while the
                    // outer library page still owns the surrounding content.
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(640.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(
                            items = uiState.libraryEntries,
                            key = { it.libraryGridKey() },
                        ) { entry ->
                            when (entry) {
                                is LibraryDisplayEntry.Book -> {
                                    val wp = entry.item
                                    val selected = selectionState.isSelected(entry)
                                    SelectableItemOverlay(
                                        isSelected = selected,
                                        isSelectionActive = isSelectionActive,
                                        contentDescriptionLabel = wp.item.title,
                                        onToggleSelection = {
                                            viewModel.toggleBookSelection(wp.item.id)
                                        },
                                        onLongPress = {
                                            viewModel.enterSelectionAndToggleBook(wp.item.id)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        LibraryGridItem(
                                            item = wp.item,
                                            progress = wp.progress?.progress ?: 0.0,
                                            onClick = {
                                                if (isSelectionActive) {
                                                    viewModel.toggleBookSelection(wp.item.id)
                                                } else {
                                                    viewModel.onItemTap(wp.item, onNavigateToBookDetail)
                                                }
                                            },
                                            onLongClick = {
                                                viewModel.enterSelectionAndToggleBook(wp.item.id)
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                is LibraryDisplayEntry.Series -> {
                                    val selected = selectionState.isSelected(entry)
                                    SelectableItemOverlay(
                                        isSelected = selected,
                                        isSelectionActive = isSelectionActive,
                                        contentDescriptionLabel = entry.shelf.name,
                                        onToggleSelection = {
                                            viewModel.toggleSeriesSelection(entry.shelf.name)
                                        },
                                        onLongPress = {
                                            viewModel.enterSelectionAndToggleSeries(entry.shelf.name)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        SeriesGridItem(
                                            shelf = entry.shelf,
                                            onClick = {
                                                if (isSelectionActive) {
                                                    viewModel.toggleSeriesSelection(entry.shelf.name)
                                                } else {
                                                    selectedSeries = entry.shelf
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }

                Spacer(Modifier.height(24.dp))

                if (selectedLibraryTab == LibraryTab.Inbox) {
                    TorBoxInboxSection(
                        uiState = uiState,
                        onAdd = viewModel::addTorrentToLibrary,
                        onMediaTypeFilter = viewModel::setInboxMediaTypeFilter,
                        onSearchQueryChange = viewModel::setInboxSearchQuery,
                    )
                }

                // Kindle export progress/status card
                uiState.kindleExportStatus?.let { status ->
                    KindleExportProgressCard(
                        status = status,
                        onDismiss = viewModel::dismissKindleExportStatus,
                        onRetry = viewModel::retryKindleExport,
                        onOpenSettings = onNavigateToSettings,
                    )
                    Spacer(Modifier.height(12.dp))
                }

                Spacer(Modifier.height(16.dp))
            }
            }
        }

        // Bulk actions toolbar anchored at bottom
        BulkActionsToolbar(
            selectedCount = selectedCount,
            canSelectAll = selectionState.canSelectAll(uiState.libraryEntries),
            onSelectAll = viewModel::selectAll,
            onClear = viewModel::clearSelection,
            onAddToCollection = viewModel::showAddToCollectionForSelection,
            onRemoveFromLibrary = viewModel::requestRemoveForSelection,
            onExportToDevice = viewModel::requestExportForSelection,
            onExportToKindle = viewModel::showKindleExport,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        pendingDelete?.let { item ->
            ConfirmDeleteDialog(
                item = item,
                onDismiss = { pendingDelete = null },
                onConfirm = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.removeItem(item)
                    pendingDelete = null
                },
            )
        }

        selectedSeries?.let { shelf ->
            SeriesChooserDialog(
                shelf = shelf,
                onDismiss = { selectedSeries = null },
                onItemClick = { item ->
                    selectedSeries = null
                    viewModel.onItemTap(item, onNavigateToBookDetail)
                },
                onRemove = { item ->
                    selectedSeries = null
                    pendingDelete = item
                },
            )
        }

        uiState.addToCollectionItemId?.let { itemId ->
            val item = uiState.items.firstOrNull { it.item.id == itemId }?.item
            if (item != null) {
                // Bulk vs single: when addToCollectionSelectionIds is non-empty,
                // the sheet applies the chosen collection to every id in the
                // set (and surfaces the count in the title); otherwise it's the
                // single-item context menu that the old code path handled.
                val bulkSelection = uiState.addToCollectionSelectionIds
                if (bulkSelection.isNotEmpty()) {
                    AddToCollectionSheet(
                        item = item,
                        collections = uiState.collections,
                        refs = uiState.collectionItemRefs,
                        titleOverride = if (bulkSelection.size > 1)
                            "Add ${bulkSelection.size} books to collection" else null,
                        onDismiss = viewModel::dismissAddToCollection,
                        onCreateCollection = { showCreateCollectionDialog = true },
                        onAdd = { collectionId ->
                            viewModel.addItemsToCollection(collectionId, bulkSelection)
                        },
                        onRemoveFromLibrary = {
                            viewModel.dismissAddToCollection()
                            viewModel.requestRemoveForSelection()
                        },
                    )
                } else {
                    AddToCollectionSheet(
                        item = item,
                        collections = uiState.collections,
                        refs = uiState.collectionItemRefs,
                        onDismiss = viewModel::dismissAddToCollection,
                        onCreateCollection = { showCreateCollectionDialog = true },
                        onAdd = { collectionId ->
                            viewModel.addItemToCollection(collectionId, itemId)
                        },
                        onRemoveFromLibrary = {
                            viewModel.dismissAddToCollection()
                            pendingDelete = item
                        },
                    )
                }
            } else {
                viewModel.dismissAddToCollection()
            }
        }

        // Bulk-delete confirm: same dialog UX as the single-item case but
        // the confirm action iterates the whole selection.
        uiState.pendingBulkDeletePrimary?.let { primary ->
            val ids = uiState.pendingBulkDelete ?: setOf(primary.id)
            val extra = (ids.size - 1).coerceAtLeast(0)
            ConfirmDeleteDialog(
                item = primary,
                onDismiss = viewModel::dismissBulkDelete,
                onConfirm = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.removeItems(ids)
                },
            )
        }

        if (showCreateCollectionDialog) {
            CollectionNameDialog(
                title = "Create Collection",
                initialName = "",
                confirmLabel = "Create",
                onDismiss = { showCreateCollectionDialog = false },
                onConfirm = { name ->
                    viewModel.createCollection(name)
                    showCreateCollectionDialog = false
                },
            )
        }

        if (showManageCollectionsDialog) {
            ManageCollectionsDialog(
                collections = uiState.collections,
                error = uiState.collectionError,
                message = uiState.collectionMessage,
                onDismiss = { showManageCollectionsDialog = false },
                onRename = { renameCollection = it },
                onDelete = { deleteCollection = it },
            )
        }

        renameCollection?.let { collection ->
            CollectionNameDialog(
                title = "Rename Collection",
                initialName = collection.name,
                confirmLabel = "Rename",
                onDismiss = { renameCollection = null },
                onConfirm = { name ->
                    viewModel.renameCollection(collection.id, name)
                    renameCollection = null
                },
            )
        }

        deleteCollection?.let { collection ->
            ConfirmDeleteCollectionDialog(
                collection = collection,
                onDismiss = { deleteCollection = null },
                onConfirm = {
                    viewModel.deleteCollection(collection.id)
                    deleteCollection = null
                },
            )
        }

        // Kindle export bottom sheet
        if (uiState.showKindleExportSheet) {
            val allSelectedItems = remember(uiState.selectionState, uiState.libraryEntries) {
                val seriesItems = uiState.libraryEntries
                    .filterIsInstance<LibraryDisplayEntry.Series>()
                    .filter { it.shelf.name in uiState.selectionState.selectedSeriesNames }
                    .flatMap { it.shelf.items.map { wp -> wp.item } }
                val bookItems = uiState.libraryEntries
                    .filterIsInstance<LibraryDisplayEntry.Book>()
                    .filter { it.item.item.id in uiState.selectionState.selectedItemIds }
                    .map { it.item.item }
                (seriesItems + bookItems).distinctBy { it.id }
            }
            val kindleExportable = allSelectedItems.filter { it.mediaType == MediaType.EBOOK }
            val audiobookCount = allSelectedItems.size - kindleExportable.size

            KindleExportBottomSheet(
                selectedItems = kindleExportable,
                audiobookCount = audiobookCount,
                kindleEmail = uiState.kindleEmail,
                onSend = viewModel::sendToKindle,
                onDismiss = viewModel::dismissKindleExport,
                onNavigateToSettings = onNavigateToSettings,
            )
        }
    }

    // ---- top-level composables below ----
}

private fun LibraryDisplayEntry.libraryGridKey(): String = when (this) {
    is LibraryDisplayEntry.Book -> "book:${item.item.id}"
    is LibraryDisplayEntry.Series -> "series:${shelf.name}"
}

@Composable
private fun ImportStatus(
    uiState: LibraryUiState,
    onDismiss: () -> Unit,
) {
    if (uiState.isImporting) {
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceContainerLow)
                .padding(12.dp),
        ) {
            Text(
                "Importing files...",
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { uiState.importProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = Primary,
                trackColor = SurfaceContainerHighest,
            )
        }
        return
    }

    val summary = uiState.importSummary ?: return
    if (!summary.hasWork) return
    Spacer(Modifier.height(12.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceContainerLow)
            .clickable(onClick = onDismiss)
            .padding(12.dp),
    ) {
        Text(
            buildString {
                append("${summary.importedCount} imported")
                if (summary.duplicateCount > 0) append(" · ${summary.duplicateCount} duplicate")
                if (summary.failures.isNotEmpty()) append(" · ${summary.failures.size} failed")
            },
            style = MaterialTheme.typography.labelLarge,
            color = if (summary.failures.isEmpty()) Primary else MaterialTheme.colorScheme.error,
        )
        summary.failures.take(3).forEach { failure ->
            Spacer(Modifier.height(4.dp))
            Text(
                failure,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
        if (summary.failures.size > 3) {
            Spacer(Modifier.height(4.dp))
            Text(
                "+${summary.failures.size - 3} more",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CollectionsSection(
    shelves: List<LibraryCollectionShelf>,
    collections: List<CollectionEntity>,
    expandedCollectionId: Long?,
    onToggleExpanded: (Long) -> Unit,
    onManage: () -> Unit,
    onCreate: () -> Unit,
    onItemClick: (LibraryItemEntity) -> Unit,
    onRemoveFromCollection: (Long, Long) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // UI UX Batch 6: demote the giant 'Custom Shelves' headline. Gold
        // eyebrow is sufficient; small collection-count summary next to
        // it gives the count info without doubling the visual weight.
        Column {
            Text(
                "COLLECTIONS",
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
                fontWeight = FontWeight.Bold,
            )
            if (collections.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "${collections.size} ${if (collections.size == 1) "collection" else "collections"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "New",
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onCreate)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Text(
                "Manage",
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onManage)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
    Spacer(Modifier.height(12.dp))

    if (collections.isEmpty()) {
        // UI UX Batch 3: empty Collections CTA. Gold border + icon +
        // title + description + CTA pill. Shown only when the user has
        // defined zero collections at all — once any collection exists,
        // we fall through to the passive hint or the shelf rows below.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        colors = listOf(
                            Primary.copy(alpha = 0.10f),
                            androidx.compose.ui.graphics.Color.Transparent,
                        ),
                    ),
                )
                .border(
                    width = 1.dp,
                    color = Primary,
                    shape = RoundedCornerShape(14.dp),
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceContainerLow)
                    .border(
                        width = 1.dp,
                        color = Primary.copy(alpha = 0.30f),
                        shape = RoundedCornerShape(10.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.CollectionsBookmark,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Group books your way",
                style = MaterialTheme.typography.titleSmall,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Collections let you organize by series, mood, or anything else.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Primary,
                modifier = Modifier.clickable(onClick = onCreate),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = androidx.compose.ui.graphics.Color.Black,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        "Create your first collection",
                        style = MaterialTheme.typography.labelMedium,
                        color = androidx.compose.ui.graphics.Color.Black,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        return
    }

    if (shelves.isEmpty()) {
        // Collections are defined but none have items in them yet — show a
        // passive hint, not the onboarding CTA. Batch 4 regression fix:
        // the previous condition `collections.isEmpty() || shelves.isEmpty()`
        // conflated 'no collection definitions' with 'collections exist but
        // are empty' and hid every existing collection behind the CTA.
        Text(
            "Create collections or long-press a book to add it to a shelf.",
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceContainerLow)
                .padding(14.dp),
        )
        Spacer(Modifier.height(24.dp))
        return
    }

    shelves.forEach { shelf ->
        val expanded = expandedCollectionId == shelf.collection.id
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onToggleExpanded(shelf.collection.id) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // UI UX Batch 6: drop the 'X items' subtitle on the row itself.
            // The header already shows 'N collections' summary; per-shelf
            // count is implicit in the thumbnails and can be inferred from
            // the chevron. Two lines per row was visual noise.
            Text(
                shelf.collection.name,
                style = MaterialTheme.typography.titleMedium,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse collection" else "Expand collection",
                tint = OnSurfaceVariant,
            )
        }

        if (expanded) {
            // UI UX Batch 5: cap expanded shelf at first 6 items + a footer
            // showing the remaining count. Keeps large shelves from eating
            // the entire viewport (5 collections × 30 books was unscrollable).
            val maxVisible = 6
            val visibleItems = shelf.items.take(maxVisible)
            val hiddenCount = shelf.items.size - visibleItems.size
            visibleItems.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { wp ->
                        CollectionGridItem(
                            item = wp.item,
                            progress = wp.progress?.progress ?: 0.0,
                            onClick = { onItemClick(wp.item) },
                            onRemove = { onRemoveFromCollection(shelf.collection.id, wp.item.id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size < 3) {
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            if (hiddenCount > 0) {
                // '+ N more' footer — tappable to expand to a dedicated screen
                // (not implemented yet, so for now it's a label).
                Text(
                    text = "+ $hiddenCount more in ${shelf.collection.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shelf.items, key = { it.item.id }) { wp ->
                    CollectionShelfItem(
                        item = wp.item,
                        progress = wp.progress?.progress ?: 0.0,
                        onClick = { onItemClick(wp.item) },
                        onRemove = { onRemoveFromCollection(shelf.collection.id, wp.item.id) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    Spacer(Modifier.height(16.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CollectionShelfItem(
    item: LibraryItemEntity,
    progress: Double,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val onLongPress = rememberHapticLongClick(onRemove)
    // UI UX Batch 5: collapsed-shelf cover thumbnail. Just the cover with
    // progress bar — no title (already on the cover), no author (would
    // duplicate and consume vertical space). 60dp wide so a row of 8
    // shelves fits in the viewport with a clear "scroll for more" cue.
    Box(
        modifier = Modifier
            .width(60.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                onLongClickLabel = "Remove from collection",
            ),
    ) {
        LibraryCoverWithProgress(item = item, progress = progress, showBadges = false)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CollectionGridItem(
    item: LibraryItemEntity,
    progress: Double,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onLongPress = rememberHapticLongClick(onRemove)
    // UI UX Batch 5: title-truncation fix. Expanded shelf items now match
    // the main library grid — author (bold) + duration + format chip line.
    // Title is on the cover; long titles no longer truncate under it.
    Column(
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongPress,
            onLongClickLabel = "Remove from collection",
        ),
    ) {
        LibraryCoverWithProgress(item = item, progress = progress)
        Spacer(Modifier.height(8.dp))
        Text(
            item.author,
            style = MaterialTheme.typography.labelMedium,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 2.dp),
        ) {
            Text(
                text = LibraryItemMeta.durationLabel(item),
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant.copy(alpha = 0.6f),
            )
            Icon(
                imageVector = if (item.mediaType == MediaType.AUDIOBOOK)
                    Icons.Filled.Headphones else Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = if (item.mediaType == MediaType.AUDIOBOOK)
                    "Audiobook" else "Ebook",
                tint = OnSurfaceVariant,
                modifier = Modifier.size(11.dp),
            )
            Text(
                text = if (item.mediaType == MediaType.AUDIOBOOK) "Audio" else "Ebook",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddToCollectionSheet(
    item: LibraryItemEntity,
    collections: List<CollectionEntity>,
    refs: List<com.forgeandfable.data.local.entity.CollectionItemCrossRef>,
    titleOverride: String? = null,
    onDismiss: () -> Unit,
    onCreateCollection: () -> Unit,
    onAdd: (Long) -> Unit,
    onRemoveFromLibrary: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = SurfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Text(
                titleOverride ?: "Add to Collection",
                style = MaterialTheme.typography.titleLarge,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
            )
            if (titleOverride == null) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(16.dp))

            collections.forEach { collection ->
                val alreadyAdded = refs.any {
                    it.collectionId == collection.id && it.libraryItemId == item.id
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceContainerLow)
                        .clickable(enabled = !alreadyAdded) { onAdd(collection.id) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            collection.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = OnSurface,
                        )
                        if (collection.isDefault) {
                            Text(
                                "Default shelf",
                                style = MaterialTheme.typography.bodyMedium,
                                color = OnSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        if (alreadyAdded) "Added" else "Add",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (alreadyAdded) OnSurfaceVariant else Primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            TextButton(onClick = onCreateCollection) {
                Text("New collection…")
            }
            TextButton(onClick = onRemoveFromLibrary) {
                Text("Remove from Library", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CollectionNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Name") },
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name) },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = SurfaceContainer,
    )
}

@Composable
private fun ManageCollectionsDialog(
    collections: List<CollectionEntity>,
    error: String?,
    message: String?,
    onDismiss: () -> Unit,
    onRename: (CollectionEntity) -> Unit,
    onDelete: (CollectionEntity) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage Collections") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                message?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Primary)
                    Spacer(Modifier.height(8.dp))
                }
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                }
                collections.forEach { collection ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                collection.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = OnSurface,
                            )
                            Text(
                                if (collection.isDefault) "Default shelf - locked" else "Custom shelf",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnSurfaceVariant,
                            )
                        }
                        TextButton(
                            enabled = !collection.isDefault,
                            onClick = { onRename(collection) },
                        ) {
                            Text("Rename")
                        }
                        TextButton(
                            enabled = !collection.isDefault,
                            onClick = { onDelete(collection) },
                        ) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
        containerColor = SurfaceContainer,
    )
}

@Composable
private fun ConfirmDeleteCollectionDialog(
    collection: CollectionEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete collection?") },
        text = {
            Text(
                "Delete '${collection.name}'? Items stay in your library; only this shelf is removed.",
                color = OnSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = SurfaceContainer,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeriesChooserDialog(
    shelf: LibrarySeriesShelf,
    onItemClick: (LibraryItemEntity) -> Unit,
    onDismiss: () -> Unit,
    onRemove: (LibraryItemEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = SurfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Column {
                Text(
                    shelf.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = OnSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${shelf.items.size} ${if (shelf.items.size == 1) "item" else "items"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurface.copy(alpha = 0.7f),
                )
            }

            Spacer(Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(shelf.items, key = { _, wp -> wp.item.id }) { _, wp ->
                    SeriesChooserItem(
                        item = wp.item,
                        progress = wp.progress?.progress ?: 0.0,
                        onClick = { onItemClick(wp.item) },
                        onRemove = { onRemove(wp.item) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SeriesChooserItem(
    item: LibraryItemEntity,
    progress: Double,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val onLongPress = rememberHapticLongClick(onRemove)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(SurfaceContainer)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                onLongClickLabel = "Remove from library",
            )
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = item.coverUrl,
            fallbackEmoji = "",
            fallbackLabel = item.title,
            modifier = Modifier.size(width = 42.dp, height = 56.dp),
            shape = RoundedCornerShape(2.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.author,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurface.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (progress > 0.0) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(SurfaceContainerHighest),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.toFloat())
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Primary),
                    )
                }
            }
        }
        item.seriesNumber?.let { seriesNumber ->
            Spacer(Modifier.width(8.dp))
            Text(
                "#${seriesNumber.formatSeriesNumberForLibrary()}",
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                maxLines = 1,
            )
        }
    }
}

private fun LibraryUiState.librarySummaryLabel(): String {
    val seriesCount = libraryEntries.count { it is LibraryDisplayEntry.Series }
    val itemLabel = "${items.size} ${if (items.size == 1) "item" else "items"}"
    return if (seriesCount == 0) {
        itemLabel
    } else {
        "$itemLabel · $seriesCount ${if (seriesCount == 1) "series" else "series"}"
    }
}
@Composable
private fun TorBoxInboxSection(
    uiState: LibraryUiState,
    onAdd: (DebridInboxItem) -> Unit,
    onMediaTypeFilter: (MediaType?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
) {
    if (!uiState.torBoxInboxEnabled) return

    // UI UX Batch 2: open by default when there are unhandled items, so the
    // user can't miss pending inbox content. Collapsed only when truly empty.
    //
    // `rememberSaveable` is keyed on nothing here — re-keying on `hasItems`
    // churns the saved bundle on every inbox update. The empty → non-empty
    // transition is handled by the LaunchedEffect below.
    val hasItems = uiState.torBoxInboxItems.isNotEmpty()
    var expanded by rememberSaveable { mutableStateOf(hasItems) }
    LaunchedEffect(hasItems) {
        if (hasItems) expanded = true
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        // UI UX Batch 9: dropped the gold accent border and tinted
        // background. The Inbox card used to anchor itself with a gold
        // border so users wouldn't forget about pending items when it
        // was a section on a busy page. Now that the inbox has its own
        // tab (with a count badge), the card-level emphasis is redundant.
        // Plain surface, same as any other content card.
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            contentColor = OnSurface,
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                "USER SOURCE INBOX",
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Debrid Inbox",
                            style = MaterialTheme.typography.titleLarge,
                            color = OnSurface,
                        )
                        // UI UX Batch 9: pending count shown as plain text. Previously
                        // wrapped in a gold Surface pill for emphasis — the
                        // tab badge already shows the count, so the in-card
                        // pill is redundant.
                        if (hasItems) {
                            Text(
                                "${uiState.torBoxInboxItems.size} new",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Book and audiobook items available to add to your library.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurface.copy(alpha = 0.7f),
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse Debrid Inbox" else "Expand Debrid Inbox",
                        tint = OnSurfaceVariant,
                    )
                }
            }

            if (expanded) {
                Spacer(Modifier.height(12.dp))
                when {
                    uiState.torBoxInboxLoading -> {
                        Text(
                            "Loading debrid inbox...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurface.copy(alpha = 0.7f),
                        )
                    }
                    uiState.torBoxInboxError != null -> {
                        Text(
                            uiState.torBoxInboxError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    uiState.torBoxInboxItems.isNotEmpty() -> {
                        // ── Search field ───────────────────────
                        OutlinedTextField(
                            value = uiState.inboxSearchQuery,
                            onValueChange = onSearchQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Search inbox...", color = OnSurface.copy(alpha = 0.5f)) },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = "Search", tint = OnSurface.copy(alpha = 0.5f))
                            },
                            trailingIcon = {
                                if (uiState.inboxSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = OnSurface.copy(alpha = 0.5f))
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceContainerLow,
                                unfocusedContainerColor = SurfaceContainerLow,
                                focusedBorderColor = Primary,
                                unfocusedBorderColor = OnSurface.copy(alpha = 0.2f),
                                focusedTextColor = OnSurface,
                                unfocusedTextColor = OnSurface,
                                cursorColor = Primary,
                            ),
                            shape = RoundedCornerShape(8.dp),
                        )
                        Spacer(Modifier.height(10.dp))

                        // ── Media type filter chips ───────────
                        val filters = listOf(
                            null to "All",
                            MediaType.EBOOK to "Ebook",
                            MediaType.AUDIOBOOK to "Audio",
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            filters.forEach { (type, label) ->
                                val selected = uiState.inboxMediaTypeFilter == type
                                Surface(
                                    color = if (selected) Primary else SurfaceContainerHigh,
                                    contentColor = if (selected) OnPrimary else OnSurface.copy(alpha = 0.8f),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { onMediaTypeFilter(type) }
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))

                        // ── Filtered results ──────────────────
                        val filteredItems = uiState.filteredInboxItems
                        if (filteredItems.isEmpty()) {
                            Text(
                                "No items match your filters.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = OnSurface.copy(alpha = 0.5f),
                            )
                        } else {
                            filteredItems.forEach { torrent ->
                                TorBoxInboxRow(
                                    item = torrent,
                                    added = uiState.torBoxAddedItemId == torrent.id,
                                    onAdd = { onAdd(torrent) },
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(24.dp))
}

@Composable
private fun TorBoxInboxRow(
    item: DebridInboxItem,
    added: Boolean,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainerLow)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    color = SurfaceVariant,
                    contentColor = OnSurfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        item.displaySource,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                // Media type badge
                val inferredType = item.inferredMediaType
                if (inferredType != null) {
                    val typeLabel = if (inferredType == MediaType.AUDIOBOOK) "Audio" else "Ebook"
                    val badgeColor = if (inferredType == MediaType.AUDIOBOOK) TertiaryContainer else SecondaryContainer
                    val badgeContent = if (inferredType == MediaType.AUDIOBOOK) OnTertiaryContainer else OnSecondaryContainer
                    Surface(
                        color = badgeColor,
                        contentColor = badgeContent,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            typeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (item.size != null) {
                    Text(
                        formatSize(item.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurface.copy(alpha = 0.7f),
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (added) PrimaryContainer else SurfaceVariant)
                .clickable(enabled = !added, onClick = onAdd)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                if (added) "Added" else "Add & Download",
                style = MaterialTheme.typography.labelMedium,
                color = if (added) SurfaceDim else OnSurface,
            )
        }
    }
}

private fun formatSize(bytes: Long?): String {
    if (bytes == null) return ""
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var size = bytes.toDouble()
    var unitIndex = 0
    while (size >= 1024 && unitIndex < units.size - 1) {
        size /= 1024
        unitIndex++
    }
    return String.format(Locale.US, "%.1f %s", size, units[unitIndex])
}

@Composable
private fun ConfirmDeleteDialog(
    item: LibraryItemEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Remove from library?",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
            )
        },
        confirmButton = {
            Text(
                "Remove",
                color = Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onConfirm)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        dismissButton = {
            Text(
                "Cancel",
                color = OnSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        containerColor = SurfaceContainer,
        titleContentColor = OnSurface,
        textContentColor = OnSurfaceVariant,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueReadingRow(
    item: LibraryItemEntity,
    progress: Double,
    isStarting: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val onLongPress = rememberHapticLongClick(onRemove)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                onLongClickLabel = "Remove from library",
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = item.coverUrl,
            fallbackEmoji = "",
            fallbackLabel = item.title,
            modifier = Modifier.size(width = 48.dp, height = 66.dp),
            shape = RoundedCornerShape(9.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Author and position share a line, as the mockup pairs them.
            Text(
                text = if (isStarting) {
                    "Starting…"
                } else {
                    "${item.author} · ${(progress * 100).toInt()}%"
                },
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(WhiteOverlay10),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.toFloat().coerceIn(0f, 1f))
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brush.horizontalGradient(listOf(PrimaryContainer, PrimaryFixed))),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        // The tinted circular play affordance from the mockup. The row itself
        // already starts playback; this makes that legible rather than adding
        // a second action.
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(Primary.copy(alpha = 0.14f))
                .border(1.dp, Primary.copy(alpha = 0.4f), RoundedCornerShape(19.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (isStarting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Primary,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}


private fun Double.formatSeriesNumberForLibrary(): String =
    if (this % 1.0 == 0.0) {
        toLong().toString()
    } else {
        toString().trimEnd('0').trimEnd('.')
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGridItem(
    item: LibraryItemEntity,
    progress: Double,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    seriesProgress: String? = null,
) {
    val onLongPress = rememberHapticLongClick(onLongClick)
    Column(
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongPress,
            onLongClickLabel = "Add to collection",
        ),
    ) {
        LibraryCoverWithProgress(
            item = item,
            progress = progress,
            seriesProgress = seriesProgress,
        )
        Spacer(Modifier.height(8.dp))
        // UI UX Batch 3: title truncation fix. Cover already carries the title
        // visually; the under-cover metadata becomes author + runtime/page count
        // + format chip. Always exactly two lines, regardless of title length.
        Text(
            item.author,
            style = MaterialTheme.typography.labelMedium,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 2.dp),
        ) {
            Text(
                text = LibraryItemMeta.durationLabel(item),
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant.copy(alpha = 0.6f),
            )
            Icon(
                imageVector = if (item.mediaType == MediaType.AUDIOBOOK)
                    Icons.Filled.Headphones else Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = if (item.mediaType == MediaType.AUDIOBOOK)
                    "Audiobook" else "Ebook",
                tint = OnSurfaceVariant,
                modifier = Modifier.size(11.dp),
            )
            Text(
                text = if (item.mediaType == MediaType.AUDIOBOOK) "Audio" else "Ebook",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LibraryCoverWithProgress(
    item: LibraryItemEntity,
    progress: Double,
    seriesProgress: String? = null,
    showBadges: Boolean = true,
) {
    Box {
        ForgeCoverImage(
            url = item.coverUrl,
            fallbackEmoji = "",
            fallbackLabel = item.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            shape = RoundedCornerShape(2.dp),
        )
        // UI UX Batch 3: standardised badge grammar.
        //   TL = source pill   (where the file came from)
        //   TR = format icon   (audiobook / ebook)
        //   BL = series chip   (only when item is in a series)
        //   BR = download state (was TL in Batch 2; moved to free TL for source)
        // Source is rendered above the format badge so the dot pattern reads
        // consistently; download sits in the lower-right opposite the source.
        // UI UX Batch 5: collapsed-shelf thumbnails suppress badges — at 60dp
        // the source pill wraps awkwardly and the format icon clips.
        if (showBadges) {
            LibrarySourceBadge(
                item = item,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
            LibraryMediaTypeBadge(
                item = item,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
            )
        }
        if (seriesProgress != null) {
            LibrarySeriesBadge(
                text = seriesProgress,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = 6.dp,
                        bottom = if (progress > 0f) 8.dp else 6.dp,
                    ),
            )
        }
        LibraryDownloadIndicator(
            item = item,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 6.dp,
                    bottom = if (progress > 0f) 8.dp else 6.dp,
                ),
        )
        if (progress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(SurfaceContainerHighest),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.toFloat())
                        .height(3.dp)
                        .background(Primary),
                )
            }
        }
    }
}

// UI UX Batch 3: series progress chip ("2/7" or "1 of 3"). Gold background so
// it pairs with the source dot colour but reads as a separate semantic (collection
// membership, not provenance).
@Composable
private fun LibrarySeriesBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Primary.copy(alpha = 0.92f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.Black,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun LibraryMediaTypeBadge(
    item: LibraryItemEntity,
    modifier: Modifier = Modifier,
) {
    val isAudio = item.mediaType == MediaType.AUDIOBOOK
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Background.copy(alpha = 0.76f),
        contentColor = OnSurface,
    ) {
        Icon(
            imageVector = if (isAudio) Icons.Filled.Headphones else Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = if (isAudio) "Audiobook" else "Ebook",
            modifier = Modifier
                .padding(4.dp)
                .size(13.dp),
            tint = OnSurface.copy(alpha = 0.82f),
        )
    }
}

// UI UX Batch 2: source provenance badge. Top-left position pairs with the
// download indicator below; media type stays top-right. Source = where the
// file came from (publisher/distributor), format (Headphones/MenuBook) = file type.
// Monochrome dot — colour-coding deferred (no new palette in Batch 2).
@Composable
private fun LibrarySourceBadge(
    item: LibraryItemEntity,
    modifier: Modifier = Modifier,
) {
    val sourceLabel = when (item.source) {
        com.forgeandfable.domain.model.ContentSource.TORBOX -> "TorBox"
        com.forgeandfable.domain.model.ContentSource.REAL_DEBRID -> "Debrid"
        com.forgeandfable.domain.model.ContentSource.CUSTOM_SCRAPER -> "Custom"
        com.forgeandfable.domain.model.ContentSource.AUDIBLE -> "Audible"
        com.forgeandfable.domain.model.ContentSource.OPEN_LIBRARY -> "OpenLib"
        com.forgeandfable.domain.model.ContentSource.GOOGLE_BOOKS -> "Google"
        com.forgeandfable.domain.model.ContentSource.LOCAL -> "Local"
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Background.copy(alpha = 0.76f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Primary),
            )
            Text(
                sourceLabel,
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SeriesGridItem(
    shelf: LibrarySeriesShelf,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val representative = shelf.items.first().item
    val secondBook = shelf.items.getOrNull(1)?.item
    val downloadBadgeState = shelf.items
        .map { it.item }
        .librarySeriesDownloadBadgeState()
    Column(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
        ) {
            if (secondBook != null) {
                ForgeCoverImage(
                    url = secondBook.coverUrl,
                    fallbackEmoji = "",
                    fallbackLabel = secondBook.title,
                    modifier = Modifier
                        .matchParentSize()
                        .offset(x = 7.dp, y = 5.dp)
                        .alpha(0.82f),
                    shape = RoundedCornerShape(2.dp),
                )
            }
            ForgeCoverImage(
                url = representative.coverUrl,
                fallbackEmoji = "",
                fallbackLabel = representative.title,
                modifier = Modifier
                    .matchParentSize(),
                shape = RoundedCornerShape(2.dp),
            )
            if (secondBook == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(5.dp)
                        .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                        .background(SurfaceContainerHighest.copy(alpha = 0.45f)),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                        .background(SurfaceContainerHighest.copy(alpha = 0.45f)),
                )
            }
            Text(
                "Series",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Background.copy(alpha = 0.78f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
            LibrarySeriesDownloadIndicator(
                state = downloadBadgeState,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            shelf.name,
            style = MaterialTheme.typography.labelMedium,
            color = OnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${shelf.items.size} ${if (shelf.items.size == 1) "book" else "books"}",
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurface.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LibrarySeriesDownloadIndicator(
    state: LibrarySeriesDownloadBadgeState,
    modifier: Modifier = Modifier,
) {
    val markerColor = when (state.kind) {
        LibrarySeriesDownloadBadgeKind.Downloaded -> Primary
        LibrarySeriesDownloadBadgeKind.Partial -> Primary
        LibrarySeriesDownloadBadgeKind.Downloading -> PrimaryContainer
        LibrarySeriesDownloadBadgeKind.Paused -> PrimaryContainer
        LibrarySeriesDownloadBadgeKind.Ready -> OnSurfaceVariant
        LibrarySeriesDownloadBadgeKind.Waiting -> SurfaceContainerHighest
        LibrarySeriesDownloadBadgeKind.Failed -> MaterialTheme.colorScheme.error
        LibrarySeriesDownloadBadgeKind.NotDownloaded -> OnSurfaceVariant
    }

    if (state.kind == LibrarySeriesDownloadBadgeKind.Partial) {
        Row(
            modifier = modifier
                .semantics {
                    contentDescription = state.label
                }
                .clip(RoundedCornerShape(8.dp))
                .background(Background.copy(alpha = 0.78f))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(markerColor),
            )
            Text(
                "${state.downloadedCount}/${state.totalCount}",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface,
            )
        }
        return
    }

    Box(
        modifier = modifier
            .semantics {
                contentDescription = state.label
            }
            .size(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Background.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(markerColor),
        )
    }
}

@Composable
private fun LibraryDownloadIndicator(
    item: LibraryItemEntity,
    modifier: Modifier = Modifier,
) {
    val markerColor = when {
        item.isDownloadedToDevice() -> Primary
        item.downloadStatus == DownloadStatus.DOWNLOADING -> PrimaryContainer
        item.downloadStatus == DownloadStatus.READY -> OnSurfaceVariant
        item.downloadStatus == DownloadStatus.WAITING ||
            item.downloadStatus == DownloadStatus.QUEUED -> SurfaceContainerHighest
        item.downloadStatus == DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
        else -> OnSurfaceVariant
    }

    Box(
        modifier = modifier
            .semantics {
                contentDescription = item.libraryGridDownloadBadgeLabel()
            }
            .size(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Background.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(markerColor),
        )
    }
}

/**
 * Wraps a long-press action so it also fires a [HapticFeedbackType.LongPress] tick,
 * acknowledging the gesture the moment it registers.
 */
@Composable
private fun rememberHapticLongClick(action: () -> Unit): () -> Unit {
    val haptics = LocalHapticFeedback.current
    return remember(action) {
        {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            action()
        }
    }
}

// UI UX Batch 3: small helper for under-cover metadata formatting. Audiobooks
// get "11h 42m", ebooks get page count. Fallback for missing data is "—".
private object LibraryItemMeta {
    fun durationLabel(item: LibraryItemEntity): String {
        if (item.mediaType == MediaType.AUDIOBOOK) {
            val totalMinutes = item.durationMs / 60_000L
            if (totalMinutes <= 0L) return "—"
            val hours = totalMinutes / 60L
            val minutes = totalMinutes % 60L
            return when {
                hours <= 0L -> "${minutes}m"
                minutes == 0L -> "${hours}h"
                else -> "${hours}h ${minutes}m"
            }
        }
        val pages = item.pageCount
        return when {
            pages <= 0 -> "—"
            pages == 1 -> "1 page"
            else -> "$pages pages"
        }
    }
}

@Composable
private fun LibraryFinishedFilterRow(
    selected: LibraryFinishedFilter,
    onSelect: (LibraryFinishedFilter) -> Unit,
) {
    // Wraps rather than dividing the width three ways: equal weights squeezed
    // "In progress" to an ellipsis on a narrow phone.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        LibraryFinishedFilter.entries.forEach { filter ->
            LibraryChip(
                label = filter.label,
                selected = selected == filter,
                accessibilityLabel = "Show ${filter.label.lowercase()} library items",
                onClick = { onSelect(filter) },
            )
        }
    }
}

/** Chip treatment shared with the Home and Player passes. */
@Composable
private fun LibraryChip(
    label: String,
    selected: Boolean,
    accessibilityLabel: String = label,
    compact: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val contentColor = if (selected) Primary else OnSurfaceVariant
    Box(
        modifier = Modifier
            .height(48.dp)
            .semantics { contentDescription = accessibilityLabel }
            .clickable(onClickLabel = accessibilityLabel, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (selected) Primary.copy(alpha = 0.14f) else SurfaceContainerHigh)
                .border(
                    1.dp,
                    if (selected) Primary.copy(alpha = 0.45f) else WhiteOverlay5,
                    RoundedCornerShape(18.dp),
                )
                .padding(horizontal = if (compact) 10.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = label,
                style = if (compact) {
                    MaterialTheme.typography.labelMedium
                } else {
                    MaterialTheme.typography.labelLarge
                },
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            trailing?.invoke()
        }
    }
}

@Composable
private fun LibraryHeader(
    onSearchClick: () -> Unit,
    onPeopleClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    val density = LocalDensity.current
    val compactStatusBarPadding = with(density) {
        (WindowInsets.statusBars.getTop(this).toDp() - 12.dp).coerceAtLeast(0.dp)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = compactStatusBarPadding, end = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Library",
            style = MaterialTheme.typography.headlineMedium,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ForgeCircleIconButton(
            icon = Icons.Filled.Search,
            contentDescription = "Search",
            onClick = onSearchClick,
        )
        ForgeCircleIconButton(
            icon = Icons.Filled.People,
            contentDescription = "Browse authors and narrators",
            onClick = onPeopleClick,
        )
        ForgeCircleIconButton(
            icon = Icons.Filled.Settings,
            contentDescription = "Settings",
            onClick = onSettingsClick,
        )
    }
}

// Library tabs — Browse / Reading / Shelves / Inbox.
// Home overview lives on the dedicated Home bottom-nav destination.
private enum class LibraryTab { Grid, Reading, Shelves, Inbox }

@Composable
private fun LibrarySegmentedTabs(
    selected: LibraryTab,
    onSelect: (LibraryTab) -> Unit,
    gridCount: Int,
    continueCount: Int,
    shelfCount: Int,
    inboxCount: Int,
) {
    // Chips rather than four weighted segments. At 360dp the segmented control
    // gave each tab ~80dp, which "Shelves" plus its count could not fill
    // without ellipsing; as chips they size to their content and wrap.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        LibraryTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val (label, count) = when (tab) {
                LibraryTab.Grid -> "Browse" to gridCount
                LibraryTab.Reading -> "Reading" to continueCount
                LibraryTab.Shelves -> "Shelves" to shelfCount
                LibraryTab.Inbox -> "Inbox" to inboxCount
            }
            LibraryChip(
                label = label,
                selected = isSelected,
                accessibilityLabel = "$label, $count ${if (count == 1) "item" else "items"}",
                compact = true,
                onClick = { onSelect(tab) },
                trailing = {
                    Text(
                        "$count",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) Primary else OnSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isSelected) Primary.copy(alpha = 0.18f) else SurfaceContainerHighest,
                            )
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                },
            )
        }
    }
}
