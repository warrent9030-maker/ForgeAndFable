package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.localimport.LocalFileImportMetadata
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import kotlinx.coroutines.delay
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.components.ForgeSectionHeader
import com.forgeandfable.ui.components.BulkActionsToolbar
import com.forgeandfable.ui.components.SelectableItemOverlay
import com.forgeandfable.ui.components.ForgeEmptyState
import com.forgeandfable.ui.screens.onboarding.OnboardingScreen
import com.forgeandfable.ui.screens.kindle.KindleExportBottomSheet
import com.forgeandfable.ui.screens.kindle.KindleExportProgressCard
import com.forgeandfable.domain.model.canSelectAll
import com.forgeandfable.domain.model.isSelected
import com.forgeandfable.domain.model.selectedCount
import com.forgeandfable.ui.theme.Background
import androidx.activity.compose.BackHandler
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.WhiteOverlay5

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onNavigateToBookDetail: (Long) -> Unit,
    onNavigateToSettings: () -> Unit,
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
            LocalFileImportMetadata.PICKER_MIME_TYPES,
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
                importEnabled = !uiState.isImporting,
                onImportClick = launchImportPicker,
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

            // Browse is one lazy grid: the search, filter and import rows are
            // full-width items that scroll away, so books start near the top
            // instead of below a fixed stack of controls.
            if (selectedLibraryTab == LibraryTab.Grid) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(LibraryGridMinCellWidth),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isSelectionActive) {
                                Modifier.pointerInput(Unit) {
                                    detectTapGestures(onTap = { viewModel.exitSelectionMode() })
                                }
                            } else Modifier
                        ),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            LibrarySearchField(
                                query = uiState.librarySearchQuery,
                                onQueryChange = viewModel::onLibrarySearchQueryChanged,
                                onClear = viewModel::clearLibrarySearch,
                            )
                            Spacer(Modifier.height(4.dp))
                            LibraryFinishedFilterRow(
                                selected = uiState.finishedFilter,
                                onSelect = viewModel::setFinishedFilter,
                            )
                            ImportStatus(
                                uiState = uiState,
                                onDismiss = viewModel::clearImportSummary,
                            )
                            uiState.kindleExportStatus?.let { status ->
                                Spacer(Modifier.height(12.dp))
                                KindleExportProgressCard(
                                    status = status,
                                    onDismiss = viewModel::dismissKindleExportStatus,
                                    onRetry = viewModel::retryKindleExport,
                                    onOpenSettings = onNavigateToSettings,
                                )
                            }
                        }
                    }
                    if (uiState.libraryEntries.isEmpty()) {
                        item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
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
                        }
                    }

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

                if (selectedLibraryTab == LibraryTab.Reading && uiState.inProgressItems.isEmpty()) {
                    ForgeEmptyState(
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        title = "Nothing in progress yet",
                        subtitle = "Start reading or listening to a book to see it here.",
                    )
                }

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


                Spacer(Modifier.height(24.dp))

                if (selectedLibraryTab == LibraryTab.Inbox) {
                    TorBoxInboxSection(
                        uiState = uiState,
                        onAdd = viewModel::addTorrentToLibrary,
                        onMediaTypeFilter = viewModel::setInboxMediaTypeFilter,
                        onSearchQueryChange = viewModel::setInboxSearchQuery,
                        onConnectProvider = onNavigateToSources,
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

/** Covers stay at least this wide: three across on a phone, more on a tablet. */
private val LibraryGridMinCellWidth = 104.dp
private const val IMPORT_SUMMARY_VISIBLE_MS = 6_000L

@Composable
private fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                "Search your library",
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant.copy(alpha = 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
            if (query.isNotEmpty()) {
                IconButton(onClick = onClear) {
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
    // A clean import needs no reading; failures stay until tapped away.
    if (summary.failures.isEmpty()) {
        LaunchedEffect(summary) {
            delay(IMPORT_SUMMARY_VISIBLE_MS)
            onDismiss()
        }
    }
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
