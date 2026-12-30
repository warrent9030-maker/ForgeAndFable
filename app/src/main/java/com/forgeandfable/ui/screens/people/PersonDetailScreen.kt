package com.forgeandfable.ui.screens.people

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class PersonDetailUiState(val items: List<LibraryItemEntity> = emptyList(), val error: String? = null)
data class PeopleBrowseUiState(val authors: List<String> = emptyList(), val narrators: List<String> = emptyList(), val error: String? = null)

@HiltViewModel
class PeopleBrowseViewModel @Inject constructor(repository: LibraryRepository) : ViewModel() {
    val uiState = combine(repository.observeAuthors(), repository.observeNarrators()) { authors, narrators ->
        PeopleBrowseUiState(authors, narrators)
    }.catch { emit(PeopleBrowseUiState(error = it.message ?: "Unable to load people")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PeopleBrowseUiState())
}

@Composable
fun PeopleBrowseScreen(viewModel: PeopleBrowseViewModel, onBack: () -> Unit, onPersonClick: (String, String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sections = peopleBrowseSections(state.authors, state.narrators)
    Column(Modifier.fillMaxSize().background(Background).navigationBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary)
            }
            Text(
                "Authors & narrators",
                style = MaterialTheme.typography.headlineSmall,
                color = OnSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        val error = state.error
        if (error != null) {
            Text(error, color = OnSurfaceVariant, modifier = Modifier.padding(24.dp))
            return@Column
        }
        if (!sections.hasSections) {
            Text("No authors or narrators yet.", color = OnSurfaceVariant, modifier = Modifier.padding(24.dp))
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            sections.authorsHeading?.let { heading ->
                item {
                    Text(
                        heading,
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                }
                items(state.authors, key = { "author:$it" }) { name ->
                    PersonBrowseRow(name) { onPersonClick("author", name) }
                }
            }
            sections.narratorsHeading?.let { heading ->
                item {
                    Text(
                        heading,
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                    )
                }
                items(state.narrators, key = { "narrator:$it" }) { name ->
                    PersonBrowseRow(name) { onPersonClick("narrator", name) }
                }
            }
        }
    }
}

@Composable
private fun PersonBrowseRow(name: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceContainer)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            color = OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@HiltViewModel
class PersonDetailViewModel @Inject constructor(repository: LibraryRepository, savedStateHandle: SavedStateHandle) : ViewModel() {
    val name: String = savedStateHandle.get<String>("name").orEmpty()
    val kind: String = savedStateHandle.get<String>("kind").orEmpty()
    val uiState: StateFlow<PersonDetailUiState> = (if (kind.equals("narrator", ignoreCase = true)) repository.observeItemsByNarrator(name) else repository.observeItemsByAuthor(name))
        .map { PersonDetailUiState(items = it) }
        .catch { emit(PersonDetailUiState(error = it.message ?: "Unable to load titles")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PersonDetailUiState())
}

@Composable
fun PersonDetailScreen(viewModel: PersonDetailViewModel, onBack: () -> Unit, onItemClick: (Long) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Background).navigationBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    viewModel.name.ifBlank { personRoleLabel(viewModel.kind) },
                    style = MaterialTheme.typography.headlineSmall,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    personDetailSubtitle(viewModel.kind, state.items.size, state.error != null),
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val error = state.error
        when {
            error != null -> Text(error, color = OnSurfaceVariant, modifier = Modifier.padding(24.dp))
            state.items.isEmpty() -> Text("No matching titles in your library.", color = OnSurfaceVariant, modifier = Modifier.padding(24.dp))
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.items, key = { it.id }) { item ->
                    PersonTitleRow(item, viewModel.kind) { onItemClick(item.id) }
                }
            }
        }
    }
}

@Composable
private fun PersonTitleRow(item: LibraryItemEntity, kind: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceContainer)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = item.coverUrl,
            fallbackLabel = item.title,
            modifier = Modifier.size(width = 48.dp, height = 68.dp),
            shape = RoundedCornerShape(6.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            personItemSecondaryLine(kind, item)?.let { subtitle ->
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                personMediaTypeLabel(item.mediaType),
                style = MaterialTheme.typography.labelSmall,
                color = OnSurfaceVariant,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .background(SurfaceContainerHigh, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
