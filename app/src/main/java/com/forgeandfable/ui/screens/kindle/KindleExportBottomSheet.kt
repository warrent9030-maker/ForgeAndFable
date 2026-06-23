package com.forgeandfable.ui.screens.kindle

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.export.KindleEmailValidator
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant

/**
 * Bottom sheet shown when the user initiates Export to Kindle from the bulk actions toolbar.
 *
 * @param selectedItems The books currently selected for export.
 * @param defaultKindleEmail Pre-filled Kindle email from user settings (if any).
 * @param onSend Called with the confirmed email address; caller enqueues KindleExportWorker.
 * @param onDismiss Sheet close request.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KindleExportBottomSheet(
    selectedItems: List<LibraryItemEntity>,
    defaultKindleEmail: String,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var email by remember { mutableStateOf(defaultKindleEmail) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                text = "Export to Kindle",
                style = MaterialTheme.typography.headlineSmall,
                color = OnSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${selectedItems.size} book(s) selected",
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.heightIn(max = 200.dp),
            ) {
                items(selectedItems) { item ->
                    Text(
                        text = "• ${item.title}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Kindle email address") },
                singleLine = true,
                isError = email.isNotBlank() && !KindleEmailValidator.isValid(email),
                supportingText = {
                    KindleEmailValidator.validationMessage(email)?.let { msg ->
                        Text(msg, color = MaterialTheme.colorScheme.error)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = { onSend(email.trim()) },
                enabled = selectedItems.isNotEmpty() && KindleEmailValidator.isValid(email.trim()),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Send to Kindle")
            }
        }
    }
}
