package com.forgeandfable.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.backup.BackupImportSummary
import com.forgeandfable.data.backup.LibraryBackupPreferences
import com.forgeandfable.data.backup.LibrarySnapshotStore
import com.forgeandfable.data.backup.RestoreFromSnapshotUseCase
import com.forgeandfable.data.backup.RestoreOffer
import com.forgeandfable.data.backup.RestoreOfferPolicy
import com.forgeandfable.data.backup.SnapshotSummary
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The one place a returning user meets their old library.
 *
 * A phone restored from a backup comes up with an empty database and a snapshot
 * in its files, because Android carries `files/library-snapshot/` and does not
 * carry the Room database. Without this, that user sees "Your shelf is empty"
 * and has no reason to believe anything survived.
 */
@HiltViewModel
class LibraryBackupViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val snapshotStore: LibrarySnapshotStore,
    private val restoreFromSnapshot: RestoreFromSnapshotUseCase,
    private val preferences: LibraryBackupPreferences,
) : ViewModel() {

    data class UiState(
        val libraryItemCount: Int = 0,
        val snapshot: SnapshotSummary? = null,
        val offer: RestoreOffer = RestoreOffer.NO_SNAPSHOT,
        val protectionNoteDismissed: Boolean = false,
        val isRestoring: Boolean = false,
        val restored: BackupImportSummary? = null,
        val error: String? = null,
    ) {
        /** True once a restore has run, so the card can report it instead of offering it again. */
        val showsResult: Boolean get() = restored != null

        val isVisible: Boolean
            get() = showsResult || offer == RestoreOffer.OFFER ||
                (offer == RestoreOffer.NO_SNAPSHOT && !protectionNoteDismissed)
    }

    private val _uiState = MutableStateFlow(
        UiState(protectionNoteDismissed = preferences.isProtectionNoteDismissed()),
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            libraryRepository.observeAll().collect { items -> refresh(items.size) }
        }
    }

    private suspend fun refresh(libraryItemCount: Int) {
        val snapshot = snapshotStore.latest()
        val offer = RestoreOfferPolicy.decide(
            libraryItemCount = libraryItemCount,
            snapshot = snapshot,
            dismissed = preferences.isRestoreOfferDismissed(),
        )
        _uiState.update {
            it.copy(libraryItemCount = libraryItemCount, snapshot = snapshot, offer = offer)
        }
    }

    fun restore() {
        if (_uiState.value.isRestoring) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true, error = null) }
            restoreFromSnapshot.restore().fold(
                onSuccess = { summary ->
                    _uiState.update { it.copy(isRestoring = false, restored = summary) }
                },
                onFailure = { failure ->
                    _uiState.update {
                        it.copy(
                            isRestoring = false,
                            error = failure.message ?: "Could not restore from the automatic backup.",
                        )
                    }
                },
            )
        }
    }

    fun dismissRestoreOffer() {
        preferences.dismissRestoreOffer()
        viewModelScope.launch { refresh(_uiState.value.libraryItemCount) }
    }

    fun dismissProtectionNote() {
        preferences.dismissProtectionNote()
        _uiState.update { it.copy(protectionNoteDismissed = true) }
    }

    fun dismissResult() {
        _uiState.update { it.copy(restored = null, error = null) }
    }
}

/**
 * Sits under the empty shelf: offers the library the device is holding, or says
 * plainly what is protecting the library when it is holding nothing.
 */
@Composable
fun LibraryBackupCard(
    onOpenBackupSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryBackupViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    if (!uiState.isVisible) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerHigh)
            .padding(16.dp),
    ) {
        val restored = uiState.restored
        when {
            restored != null -> RestoredContent(restored, viewModel::dismissResult)
            uiState.offer == RestoreOffer.OFFER -> OfferContent(uiState, viewModel)
            else -> ProtectionContent(uiState, onOpenBackupSettings, viewModel::dismissProtectionNote)
        }
    }
}

@Composable
private fun RestoredContent(summary: BackupImportSummary, onDismiss: () -> Unit) {
    val books = summary.importedItems + summary.mergedItems
    Text(
        "Your library is back",
        style = MaterialTheme.typography.titleSmall,
        color = OnSurface,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        buildString {
            append("$books ${if (books == 1) "book" else "books"} with their reading positions and collections.")
            append(" Book files were not part of the backup: re-import them")
            if (summary.needingRedownload > 0) {
                append(" or let the ${summary.needingRedownload} provider downloads finish")
            }
            append(".")
        },
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    TextButton(onClick = onDismiss, contentPadding = PaddingValues(0.dp)) {
        Text("Dismiss", style = MaterialTheme.typography.labelMedium, color = Primary)
    }
}

@Composable
private fun OfferContent(
    uiState: LibraryBackupViewModel.UiState,
    viewModel: LibraryBackupViewModel,
) {
    val snapshot = uiState.snapshot
    Text(
        "Restore your library?",
        style = MaterialTheme.typography.titleSmall,
        color = OnSurface,
    )
    Spacer(Modifier.height(6.dp))
    val bookCount = snapshot?.libraryItemCount ?: 0
    Text(
        "This device holds a backup from ${formatSnapshotDate(snapshot?.exportedAt ?: 0L)}: " +
            "$bookCount ${if (bookCount == 1) "book" else "books"} with reading positions, " +
            "bookmarks and collections.",
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
    )
    uiState.error?.let { message ->
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = Error)
    }
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = viewModel::restore,
            enabled = !uiState.isRestoring,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = OnPrimary,
            ),
            shape = RoundedCornerShape(12.dp),
            elevation = null,
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(PrimaryFixed, PrimaryContainer))),
        ) {
            Text(
                if (uiState.isRestoring) "Restoring…" else "Restore",
                style = MaterialTheme.typography.labelLarge,
            )
        }
        TextButton(
            onClick = viewModel::dismissRestoreOffer,
            enabled = !uiState.isRestoring,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text("Not now", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
        }
    }
}

@Composable
private fun ProtectionContent(
    uiState: LibraryBackupViewModel.UiState,
    onOpenBackupSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    Text(
        "Your library isn't backed up yet",
        style = MaterialTheme.typography.titleSmall,
        color = OnSurface,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        "Your phone's own backup carries your library records, not your book files, and no copy " +
            "exists yet. A manual backup in Settings is the one copy you control if you change phones.",
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
    )
    uiState.error?.let { message ->
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = Error)
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = onOpenBackupSettings,
            colors = ButtonDefaults.buttonColors(
                containerColor = SurfaceContainerHigh,
                contentColor = Primary,
            ),
            shape = RoundedCornerShape(10.dp),
            elevation = null,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text("Backup settings", style = MaterialTheme.typography.labelMedium)
        }
        TextButton(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text("Got it", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
        }
    }
}

private fun formatSnapshotDate(timestamp: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(timestamp))
