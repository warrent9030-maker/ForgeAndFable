package com.forgeandfable.ui.screens.opds

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import coil.request.ImageRequest
import com.forgeandfable.data.localimport.LocalFileImportMetadata
import com.forgeandfable.data.opds.OpdsAcquisition
import com.forgeandfable.data.opds.OpdsDownloadState
import com.forgeandfable.data.opds.OpdsEntry
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow

@Composable
fun OpdsBrowseScreen(
    viewModel: OpdsBrowseViewModel,
    onBack: () -> Unit,
    onOpenFeed: (url: String) -> Unit,
    onOpenBook: (itemId: Long, isAudiobook: Boolean) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val openFeed by rememberUpdatedState(onOpenFeed)
    LaunchedEffect(viewModel) { viewModel.openFeed.collect { openFeed(it) } }

    Box(Modifier.fillMaxSize().background(Background)) {
        Column(Modifier.fillMaxSize()) {
            OpdsTopBar(title = uiState.title, onBack = onBack)
            when {
                uiState.isLoading && uiState.entries.isEmpty() -> CenteredBox { CircularProgressIndicator(color = Primary) }
                uiState.error != null && uiState.entries.isEmpty() -> CenteredBox {
                    MessageWithAction(message = uiState.error.orEmpty(), action = "Try again", onAction = viewModel::load)
                }
                else -> OpdsEntryList(uiState = uiState, viewModel = viewModel, onOpenFeed = onOpenFeed)
            }
        }

        uiState.selected?.let { entry ->
            BackHandler(onBack = viewModel::closeBook)
            OpdsBookPage(
                entry = entry,
                viewModel = viewModel,
                onClose = viewModel::closeBook,
                onOpenBook = onOpenBook,
            )
        }
    }
}

@Composable
private fun OpdsEntryList(
    uiState: OpdsBrowseUiState,
    viewModel: OpdsBrowseViewModel,
    onOpenFeed: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (uiState.search != null) {
            item(key = "search") {
                OpdsSearchField(
                    isSearching = uiState.isSearching,
                    error = uiState.searchError,
                    onEdited = viewModel::clearSearchError,
                    onSearch = viewModel::search,
                )
            }
        }
        if (uiState.entries.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Nothing here yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        val notes = editionNotes(uiState.entries)
        itemsIndexed(uiState.entries) { index, entry ->
            if (entry.isBook) {
                OpdsBookRow(entry = entry, note = notes[index], viewModel = viewModel, onClick = { viewModel.openBook(entry) })
            } else {
                OpdsNavigationRow(entry = entry, note = notes[index], viewModel = viewModel, onClick = { entry.navigationUrl?.let(onOpenFeed) })
            }
        }
        if (uiState.nextUrl != null || uiState.moreError != null) {
            item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    when {
                        uiState.isLoadingMore -> CircularProgressIndicator(color = Primary, modifier = Modifier.size(28.dp))
                        uiState.moreError != null -> MessageWithAction(
                            message = uiState.moreError,
                            action = "Try again",
                            onAction = viewModel::loadMore,
                        )
                        else -> OutlinedButton(onClick = viewModel::loadMore) { Text("Load more", color = Primary) }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpdsSearchField(
    isSearching: Boolean,
    error: String?,
    onEdited: () -> Unit,
    onSearch: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    Column(Modifier.padding(bottom = 8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                onEdited()
            },
            placeholder = { Text("Search this catalogue", color = OnSurface.copy(alpha = 0.65f)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = OnSurfaceVariant) },
            trailingIcon = {
                if (isSearching) CircularProgressIndicator(color = Primary, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            },
            singleLine = true,
            isError = error != null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focusManager.clearFocus()
                onSearch(query)
            }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Primary,
                unfocusedBorderColor = SurfaceContainerHighest,
                cursorColor = Primary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = Error, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun OpdsNavigationRow(entry: OpdsEntry, note: String?, viewModel: OpdsBrowseViewModel, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Some catalogues (Gutenberg's lists) lead to each book through a feed of its own, with its cover.
        if (entry.thumbnailUrl != null) {
            OpdsCover(url = entry.thumbnailUrl, viewModel = viewModel, width = 40.dp, height = 60.dp)
        } else {
            Icon(Icons.Filled.Folder, contentDescription = null, tint = Primary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall, color = OnSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            entry.summary?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // Tells apart folders with the same title, such as Gutenberg's search results.
            note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = OnSurfaceVariant)
    }
}

@Composable
private fun OpdsBookRow(entry: OpdsEntry, note: String?, viewModel: OpdsBrowseViewModel, onClick: () -> Unit) {
    val inLibrary by remember(entry) { viewModel.inLibrary(entry) }.collectAsStateWithLifecycle(false)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OpdsCover(url = entry.thumbnailUrl, viewModel = viewModel, width = 48.dp, height = 72.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall, color = OnSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (entry.authors.isNotEmpty()) {
                Text(entry.authorLine, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // Tells apart editions that share a title, such as Gutenberg's with and without images.
            note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (inLibrary) "${entry.formatsLine()} · In your library" else entry.formatsLine(),
                style = MaterialTheme.typography.labelSmall,
                color = if (entry.acquisitions.isEmpty()) OnSurfaceVariant else Primary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun OpdsBookPage(
    entry: OpdsEntry,
    viewModel: OpdsBrowseViewModel,
    onClose: () -> Unit,
    onOpenBook: (Long, Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Background)) {
        OpdsTopBar(title = "", onBack = onClose)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 32.dp),
        ) {
            Row {
                OpdsCover(url = entry.coverUrl, viewModel = viewModel, width = 112.dp, height = 168.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, style = MaterialTheme.typography.titleLarge, color = OnSurface, fontWeight = FontWeight.SemiBold)
                    if (entry.authors.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(entry.authorLine, style = MaterialTheme.typography.bodyMedium, color = OnSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            if (entry.acquisitions.isEmpty()) {
                Text(
                    "This catalogue offers no format Forge & Fable can open.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
            }
            entry.acquisitions.forEach { acquisition ->
                val state by remember(acquisition) { viewModel.downloadState(acquisition) }
                    .collectAsStateWithLifecycle(OpdsDownloadState.Idle)
                AcquisitionRow(
                    acquisition = acquisition,
                    state = state,
                    onDownload = { viewModel.download(entry, acquisition) },
                    onOpen = { itemId ->
                        onOpenBook(itemId, LocalFileImportMetadata.mediaTypeFor(acquisition.format) == MediaType.AUDIOBOOK)
                    },
                )
                Spacer(Modifier.height(10.dp))
            }
            entry.summary?.let { summary ->
                Spacer(Modifier.height(10.dp))
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = OnSurface)
            }
        }
    }
}

@Composable
private fun AcquisitionRow(
    acquisition: OpdsAcquisition,
    state: OpdsDownloadState,
    onDownload: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    val format = acquisition.format.name
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(acquisition.label ?: format, style = MaterialTheme.typography.labelLarge, color = OnSurface)
        when (state) {
            OpdsDownloadState.Idle -> PrimaryButton("Download $format", onDownload)
            OpdsDownloadState.Waiting -> Text(
                "Waiting to download. Without Wi-Fi this waits unless Allow mobile data downloads is on in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
            is OpdsDownloadState.Running -> {
                LinearProgressIndicator(
                    progress = { state.progress },
                    color = Primary,
                    trackColor = SurfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Downloading… ${(state.progress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
            is OpdsDownloadState.Done -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("In your library", style = MaterialTheme.typography.bodySmall, color = Primary, modifier = Modifier.weight(1f))
                val isAudio = LocalFileImportMetadata.mediaTypeFor(acquisition.format) == MediaType.AUDIOBOOK
                PrimaryButton(if (isAudio) "Open" else "Read now") { onOpen(state.itemId) }
            }
            is OpdsDownloadState.Failed -> {
                Text(state.message, style = MaterialTheme.typography.bodySmall, color = Error)
                PrimaryButton("Try again", onDownload)
            }
        }
    }
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Primary, contentColor = OnPrimary),
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

/** A catalogue cover; the catalogue's sign-in goes along only to its own server. */
@Composable
private fun OpdsCover(url: String?, viewModel: OpdsBrowseViewModel, width: Dp, height: Dp) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(6.dp))
            .background(SurfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = OnSurfaceVariant, modifier = Modifier.size(22.dp))
        if (url != null) {
            val request = remember(url) {
                ImageRequest.Builder(context)
                    .data(url)
                    .apply { viewModel.coverAuthorization(url)?.let { addHeader("Authorization", it) } }
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun OpdsTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = OnSurface)
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 16.dp),
        )
    }
}

@Composable
private fun CenteredBox(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun MessageWithAction(message: String, action: String, onAction: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = OnSurfaceVariant)
        OutlinedButton(onClick = onAction) { Text(action, color = Primary) }
    }
}

/**
 * A line for each entry that shares its title with another on the page
 * (Gutenberg lists each edition of a book as its own entry): the first line
 * of its summary, or else a book's download labels, or else where it leads
 * ("#345", Gutenberg's ebook number), whichever tells them apart. Its
 * search results are folders with the same title and author and nothing
 * else to go on (lens ux-2026-11-01-3). Null for every other entry; a line
 * that's already on the row isn't repeated.
 */
internal fun editionNotes(entries: List<OpdsEntry>): List<String?> {
    val notes = arrayOfNulls<String>(entries.size)
    entries.withIndex()
        .groupBy { it.value.isBook to it.value.title.trim().lowercase() }
        .values
        .filter { it.size > 1 }
        .forEach { group ->
            val firstLines = group.map { (_, entry) ->
                entry.summary?.lineSequence()?.map(String::trim)?.firstOrNull(String::isNotEmpty)
            }
            val labels = group.map { (_, entry) ->
                entry.acquisitions.mapNotNull { it.label }.distinct().joinToString(" · ").ifEmpty { null }
            }
            val places = group.map { (_, entry) -> placeHint(entry) }
            // A folder row already shows its summary's first line; only folders that match there need more.
            val isBook = group.first().value.isBook
            if (!isBook && firstLines.distinct().size == group.size) return@forEach
            val candidates = if (isBook) listOf(firstLines, labels, places) else listOf(places)
            val chosen = candidates.firstOrNull { it.distinct().size == group.size }
                ?: candidates.firstOrNull { it.distinct().size > 1 }
                ?: return@forEach
            group.forEachIndexed { position, (index, _) -> notes[index] = chosen[position]?.take(MAX_NOTE_CHARS) }
        }
    return notes.toList()
}

/** The last part of an entry's link without its extension, as "#345" when it's a number. */
private fun placeHint(entry: OpdsEntry): String? {
    val url = entry.navigationUrl ?: entry.acquisitions.firstOrNull()?.url ?: return null
    val last = url.toHttpUrlOrNull()?.pathSegments?.lastOrNull { it.isNotBlank() }?.substringBefore('.')?.takeIf(String::isNotBlank)
        ?: return null
    return if (last.all(Char::isDigit)) "#$last" else last
}

private const val MAX_NOTE_CHARS = 120

/** "EPUB · PDF", or why there's nothing to download. */
internal fun OpdsEntry.formatsLine(): String =
    acquisitions.map { it.format.name }.distinct().joinToString(" · ").ifEmpty { "No format this app opens" }
