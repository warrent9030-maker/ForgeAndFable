package com.forgeandfable.ui.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeSectionHeader
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.SurfaceContainer

@Composable
internal fun EditionsSection(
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
internal fun LinkedEditionRow(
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
internal fun EditionPickerDialog(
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
