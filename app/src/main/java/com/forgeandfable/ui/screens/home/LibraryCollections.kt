package com.forgeandfable.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow

@Composable
internal fun CollectionsSection(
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
internal fun CollectionShelfItem(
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
internal fun CollectionGridItem(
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
internal fun AddToCollectionSheet(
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
internal fun CollectionNameDialog(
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
internal fun ManageCollectionsDialog(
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
internal fun ConfirmDeleteCollectionDialog(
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
internal fun SeriesChooserDialog(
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
internal fun SeriesChooserItem(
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
