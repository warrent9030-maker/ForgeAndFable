package com.forgeandfable.ui.screens.people

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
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
    Column(Modifier.fillMaxSize().background(Background)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Authors & narrators", style = MaterialTheme.typography.headlineSmall, color = OnSurface)
        }
        state.error?.let { Text(it, color = OnSurfaceVariant, modifier = Modifier.padding(24.dp)); return@Column }
        LazyColumn(Modifier.padding(horizontal = 16.dp)) {
            item { Text("Authors", fontWeight = FontWeight.Bold, color = OnSurface, modifier = Modifier.padding(vertical = 12.dp)) }
            items(state.authors, key = { "author:$it" }) { Text(it, color = OnSurface, modifier = Modifier.fillMaxWidth().clickable { onPersonClick("author", it) }.padding(12.dp)) }
            item { Text("Narrators", fontWeight = FontWeight.Bold, color = OnSurface, modifier = Modifier.padding(vertical = 12.dp)) }
            items(state.narrators, key = { "narrator:$it" }) { Text(it, color = OnSurface, modifier = Modifier.fillMaxWidth().clickable { onPersonClick("narrator", it) }.padding(12.dp)) }
            if (state.authors.isEmpty() && state.narrators.isEmpty()) item { Text("No authors or narrators yet.", color = OnSurfaceVariant, modifier = Modifier.padding(12.dp)) }
        }
    }
}

@HiltViewModel
class PersonDetailViewModel @Inject constructor(repository: LibraryRepository, savedStateHandle: SavedStateHandle) : ViewModel() {
    val name: String = savedStateHandle.get<String>("name").orEmpty()
    private val kind: String = savedStateHandle.get<String>("kind").orEmpty()
    val uiState: StateFlow<PersonDetailUiState> = (if (kind == "narrator") repository.observeItemsByNarrator(name) else repository.observeItemsByAuthor(name))
        .map { PersonDetailUiState(items = it) }
        .catch { emit(PersonDetailUiState(error = it.message ?: "Unable to load titles")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PersonDetailUiState())
}

@Composable
fun PersonDetailScreen(viewModel: PersonDetailViewModel, onBack: () -> Unit, onItemClick: (Long) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Background)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(viewModel.name, style = MaterialTheme.typography.headlineSmall, color = OnSurface, fontWeight = FontWeight.Bold)
        }
        when {
            state.error != null -> Text(state.error.orEmpty(), color = OnSurfaceVariant, modifier = Modifier.padding(24.dp))
            state.items.isEmpty() -> Text("No matching titles in your library.", color = OnSurfaceVariant, modifier = Modifier.padding(24.dp))
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
                items(state.items, key = { it.id }) { item ->
                    Row(Modifier.fillMaxWidth().clickable { onItemClick(item.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ForgeCoverImage(
                            url = item.coverUrl,
                            modifier = Modifier.padding(end = 12.dp).fillMaxWidth(.18f),
                            fallbackLabel = item.title,
                        )
                        Column { Text(item.title, color = OnSurface, fontWeight = FontWeight.SemiBold); Text(item.author, color = OnSurfaceVariant) }
                    }
                }
            }
        }
    }
}
