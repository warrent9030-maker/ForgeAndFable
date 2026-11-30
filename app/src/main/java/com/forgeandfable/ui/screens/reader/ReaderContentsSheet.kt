package com.forgeandfable.ui.screens.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.forgeandfable.domain.epub.EpubTocEntry
import com.forgeandfable.domain.reader.BookSearch
import com.forgeandfable.domain.reader.BookSearchHit
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerLow

/** The book's table of contents and search in book, as two tabs of one sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderContentsSheet(
    toc: List<EpubTocEntry>,
    currentChapter: Int,
    /** A PDF carries an outline but no text to search, so it gets Contents alone. */
    showSearch: Boolean = true,
    chapterTitles: List<String>,
    search: ReaderSearchState,
    /** 0 for Contents, 1 for Search; hoisted so reopening the sheet returns to the last tab. */
    tab: Int,
    onTabChange: (Int) -> Unit,
    onOpenEntry: (EpubTocEntry) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenHit: (BookSearchHit) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = SurfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            if (showSearch) {
                TabRow(selectedTabIndex = tab, containerColor = SurfaceContainer) {
                    Tab(selected = tab == 0, onClick = { onTabChange(0) }, text = { Text("Contents") })
                    Tab(selected = tab == 1, onClick = { onTabChange(1) }, text = { Text("Search") })
                }
            }
            if (!showSearch || tab == 0) {
                TocList(toc, currentChapter, onOpenEntry)
            } else {
                SearchPane(search, chapterTitles, onQueryChange, onOpenHit)
            }
        }
    }
}

@Composable
private fun TocList(
    toc: List<EpubTocEntry>,
    currentChapter: Int,
    onOpenEntry: (EpubTocEntry) -> Unit,
) {
    // The entry for the chapter on screen, or the section it falls inside.
    val current = remember(toc, currentChapter) {
        toc.indexOfFirst { it.chapterIndex == currentChapter }
            .takeIf { it >= 0 }
            ?: toc.indexOfLast { it.chapterIndex < currentChapter }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 2).coerceAtLeast(0))
    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
        itemsIndexed(toc) { index, entry ->
            val isCurrent = index == current
            Text(
                entry.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) Primary else OnSurface,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "Go to ${entry.title}") { onOpenEntry(entry) }
                    .padding(
                        start = 20.dp + 16.dp * entry.depth.coerceAtMost(MAX_INDENT_LEVELS),
                        end = 20.dp,
                        top = 12.dp,
                        bottom = 12.dp,
                    ),
            )
        }
    }
}

@Composable
private fun SearchPane(
    search: ReaderSearchState,
    chapterTitles: List<String>,
    onQueryChange: (String) -> Unit,
    onOpenHit: (BookSearchHit) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = search.query,
            onValueChange = onQueryChange,
            singleLine = true,
            placeholder = { Text("Search this book") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (search.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
        val status = when {
            search.query.trim().length < BookSearch.MIN_QUERY_LENGTH ->
                "Type at least ${BookSearch.MIN_QUERY_LENGTH} characters."
            search.isSearching -> null
            search.completed && search.hits.isEmpty() -> "No matches."
            search.truncated -> "Showing the first ${search.hits.size} matches."
            search.completed -> if (search.hits.size == 1) "1 match" else "${search.hits.size} matches"
            else -> null
        }
        if (search.isSearching) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Primary, modifier = Modifier.size(28.dp))
            }
        }
        status?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(search.hits) { index, hit ->
                if (index == 0 || search.hits[index - 1].chapterIndex != hit.chapterIndex) {
                    Text(
                        chapterTitles.getOrNull(hit.chapterIndex)?.ifBlank { null }
                            ?: "Chapter ${hit.chapterIndex + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                    )
                }
                Text(
                    buildAnnotatedString {
                        append(hit.snippet.substring(0, hit.matchStart))
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Primary)) {
                            append(hit.snippet.substring(hit.matchStart, hit.matchEnd))
                        }
                        append(hit.snippet.substring(hit.matchEnd))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceContainerLow)
                        .clickable(onClickLabel = "Open this match") { onOpenHit(hit) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private const val MAX_INDENT_LEVELS = 4
