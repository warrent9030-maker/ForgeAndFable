package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.domain.reader.HighlightColor
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerLow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarkSheet(
    bookmarks: List<BookmarkEntity>,
    highlights: List<HighlightEntity> = emptyList(),
    allowHighlights: Boolean = false,
    onDismiss: () -> Unit,
    onAddBookmark: () -> Unit,
    onJumpToBookmark: (BookmarkEntity) -> Unit,
    onSaveBookmarkNote: (BookmarkEntity, String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onAddHighlight: (String, String) -> Unit = { _, _ -> },
    onDeleteHighlight: (Long) -> Unit = {},
    /** Pages that cannot select text (PDF) keep the typed-in highlight form. */
    manualHighlightEntry: Boolean = true,
    onJumpToHighlight: (HighlightEntity) -> Unit = {},
    onEditHighlight: (HighlightEntity) -> Unit = {},
    onShareHighlights: () -> Unit = {},
    onSaveHighlights: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var highlightText by remember { mutableStateOf("") }
    var highlightNote by remember { mutableStateOf("") }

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
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Bookmarks & Notes",
                        style = MaterialTheme.typography.titleLarge,
                        color = OnSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${bookmarks.size} bookmarks",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurfaceVariant,
                    )
                }
                TextButton(onClick = onAddBookmark) {
                    Text("Add")
                }
            }

            Spacer(Modifier.height(12.dp))

            if (bookmarks.isEmpty()) {
                Text(
                    "No bookmarks yet. Add one at the current position.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceContainerLow)
                        .padding(12.dp),
                )
            } else {
                bookmarks.forEach { bookmark ->
                    BookmarkRow(
                        bookmark = bookmark,
                        onJump = { onJumpToBookmark(bookmark) },
                        onSaveNote = { note -> onSaveBookmarkNote(bookmark, note) },
                        onDelete = { onDeleteBookmark(bookmark.id) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            if (allowHighlights) {
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Highlights",
                        style = MaterialTheme.typography.titleMedium,
                        color = OnSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (highlights.isNotEmpty()) {
                        Box {
                            var exportMenuOpen by remember { mutableStateOf(false) }
                            TextButton(onClick = { exportMenuOpen = true }) {
                                Text("Export highlights")
                            }
                            DropdownMenu(
                                expanded = exportMenuOpen,
                                onDismissRequest = { exportMenuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Share as Markdown") },
                                    onClick = {
                                        exportMenuOpen = false
                                        onShareHighlights()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Save Markdown file") },
                                    onClick = {
                                        exportMenuOpen = false
                                        onSaveHighlights()
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (manualHighlightEntry) {
                    OutlinedTextField(
                        value = highlightText,
                        onValueChange = { highlightText = it },
                        label = { Text("Selected text") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = highlightNote,
                        onValueChange = { highlightNote = it },
                        label = { Text("Note") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        enabled = highlightText.isNotBlank(),
                        onClick = {
                            onAddHighlight(highlightText, highlightNote)
                            highlightText = ""
                            highlightNote = ""
                        },
                    ) {
                        Text("Save Highlight")
                    }
                } else if (highlights.isEmpty()) {
                    Text(
                        "Press and hold text in the book, then choose Highlight or Add note.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceContainerLow)
                            .padding(12.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                highlights.forEach { highlight ->
                    HighlightRow(
                        highlight = highlight,
                        onJump = { onJumpToHighlight(highlight) },
                        onEdit = { onEditHighlight(highlight) },
                        onDelete = { onDeleteHighlight(highlight.id) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun BookmarkRow(
    bookmark: BookmarkEntity,
    onJump: () -> Unit,
    onSaveNote: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var note by remember(bookmark.id, bookmark.note) { mutableStateOf(bookmark.note) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .padding(12.dp),
    ) {
        Text(
            bookmark.label.ifBlank { "Saved position" },
            style = MaterialTheme.typography.labelLarge,
            color = OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            modifier = Modifier.fillMaxWidth(),
        )
        Row {
            TextButton(onClick = onJump) { Text("Jump") }
            TextButton(onClick = { onSaveNote(note) }) { Text("Save Note") }
            TextButton(onClick = onDelete) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun HighlightRow(
    highlight: HighlightEntity,
    onJump: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val swatch = HighlightColor.fromId(highlight.color).swatchColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .height(IntrinsicSize.Min),
    ) {
        Box(
            Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(swatch),
        )
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                highlight.selectedText,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                highlightPositionLabel(highlight),
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
            if (highlight.note.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    highlight.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row {
                TextButton(onClick = onJump) { Text("Jump") }
                TextButton(onClick = onEdit) { Text("Edit", color = Primary) }
                TextButton(onClick = onDelete) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun highlightPositionLabel(highlight: HighlightEntity): String =
    if (highlight.locator.startsWith("page:")) {
        "Page ${highlight.pageNumber}"
    } else {
        "Chapter ${highlight.chapterIndex + 1}"
    }

/** Opaque swatch colour for a highlight, shared by the notes list and the editor. */
internal fun HighlightColor.swatchColor(): Color = Color(("FF" + swatchHex.removePrefix("#")).toLong(16))
