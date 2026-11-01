package com.forgeandfable.ui.screens.opds

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.data.opds.OpdsCatalogue
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import kotlinx.coroutines.delay

/** The Sources screen's OPDS catalogues: each opens its browser; Add checks the address first. */
@Composable
fun OpdsCatalogueSection(
    onOpenCatalogue: (OpdsCatalogue) -> Unit,
    viewModel: OpdsCataloguesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingRemoval by remember { mutableStateOf<OpdsCatalogue?>(null) }

    LaunchedEffect(uiState.message) {
        if (uiState.message != null) {
            delay(4_000)
            viewModel.clearMessage()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (uiState.catalogues.isEmpty()) {
            Text(
                "Browse and download from your own Calibre, Calibre-Web, Komga or Kavita library.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
        uiState.catalogues.forEach { catalogue ->
            OpdsCatalogueRow(
                catalogue = catalogue,
                onOpen = { onOpenCatalogue(catalogue) },
                onRemove = { pendingRemoval = catalogue },
            )
        }
        uiState.message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Primary)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceContainerLow)
                .clickable(onClick = viewModel::openAddDialog)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = Primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Add OPDS catalogue",
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    if (uiState.isAddDialogOpen) {
        AddOpdsCatalogueDialog(
            isChecking = uiState.isChecking,
            error = uiState.addError,
            onEdited = viewModel::clearAddError,
            onAdd = viewModel::add,
            onDismiss = viewModel::dismissAddDialog,
        )
    }

    uiState.pendingPlainHttp?.let { pending ->
        PlainHttpWarningDialog(pending = pending, onConfirm = viewModel::confirmPlainHttp, onDismiss = viewModel::cancelPlainHttp)
    }

    pendingRemoval?.let { catalogue ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("Remove catalogue?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "Remove ${catalogue.title} and its saved sign-in? Books you downloaded from it stay in your library.",
                    color = OnSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.remove(catalogue)
                    pendingRemoval = null
                }) { Text("Remove", color = Error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) { Text("Cancel", color = OnSurfaceVariant) }
            },
            containerColor = SurfaceContainer,
            titleContentColor = OnSurface,
            textContentColor = OnSurfaceVariant,
        )
    }
}

@Composable
private fun OpdsCatalogueRow(
    catalogue: OpdsCatalogue,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .clickable(onClickLabel = "Browse", onClick = onOpen)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = Primary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                catalogue.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (catalogue.hasCredentials) "${catalogue.host} · signed in" else catalogue.host,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Stays visible after the one-time warning: a sign-in here travels in the clear (lens ux-2026-11-01-6).
            if (catalogue.isPlainHttp) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Icon(Icons.Outlined.LockOpen, contentDescription = null, tint = Error, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Not encrypted", style = MaterialTheme.typography.labelSmall, color = Error)
                }
            }
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Outlined.Delete, contentDescription = "Remove ${catalogue.title}", tint = OnSurfaceVariant)
        }
    }
}

/** Shown before a home server on plain http:// is saved. */
@Composable
private fun PlainHttpWarningDialog(pending: PendingCatalogue, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connection isn't encrypted") },
        text = {
            Text(
                "${pending.host} uses plain http://. Anyone on your network can read what the app sends and receives" +
                    (if (pending.hasPassword) ", including your password" else "") +
                    ". Add it only if it's a server in your home.",
                color = OnSurfaceVariant,
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Add anyway", color = Error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = OnSurfaceVariant) } },
        containerColor = SurfaceContainer,
        titleContentColor = OnSurface,
        textContentColor = OnSurfaceVariant,
    )
}

@Composable
private fun AddOpdsCatalogueDialog(
    isChecking: Boolean,
    error: String?,
    onEdited: () -> Unit,
    onAdd: (address: String, username: String, password: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var address by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Primary,
        unfocusedBorderColor = SurfaceContainerHighest,
        cursorColor = Primary,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add OPDS catalogue") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it; onEdited() },
                    label = { Text("Catalogue address") },
                    placeholder = { Text("https://books.example.com/opds") },
                    singleLine = true,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; onEdited() },
                    label = { Text("Username (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; onEdited() },
                    label = { Text("Password (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error, style = MaterialTheme.typography.bodySmall, color = Error)
                } else if (address.trim().startsWith("http://", ignoreCase = true)) {
                    Text(
                        "Plain http:// isn't encrypted. It's only for a server on your home network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                } else {
                    Text(
                        "The app only talks to this server. Your sign-in is stored encrypted on this device and left out of backups.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            val canAdd = !isChecking && address.isNotBlank()
            TextButton(
                onClick = { onAdd(address, username, password) },
                enabled = canAdd,
            ) {
                Text(if (isChecking) "Checking…" else "Add", color = if (canAdd) PrimaryContainer else OnSurfaceVariant)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = OnSurfaceVariant) }
        },
        containerColor = SurfaceContainer,
        titleContentColor = OnSurface,
        textContentColor = OnSurfaceVariant,
    )
}
