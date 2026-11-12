package com.forgeandfable.ui.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.metadata.ArtworkCandidate
import com.forgeandfable.domain.metadata.ArtworkCandidates
import com.forgeandfable.domain.metadata.ArtworkOrigin
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Outline
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.WhiteOverlay5

@Composable
internal fun MetadataEditDialog(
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
internal fun ArtworkPicker(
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
internal fun ArtworkThumbnail(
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
internal fun DeliveryPreferenceSelector(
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
