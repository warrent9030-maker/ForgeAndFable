package com.forgeandfable.ui.screens.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.domain.model.DownloadStatus

@Composable
fun DownloadsScreen(viewModel: LibraryViewModel, onBack: () -> Unit, onItemClick: (Long) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LazyColumn(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
        item { TextButton(onClick = onBack) { Text("Back") } }
        item {
            HomeActiveDownloadsSection(
                items = state.allItems.activeDownloads(Int.MAX_VALUE),
                onItemClick = { onItemClick(it.id) },
                onPause = viewModel::pauseDownload, onResume = viewModel::resumeDownload,
                onCancel = viewModel::cancelDownload, onPauseAll = viewModel::pauseAllDownloads,
                onResumeAll = viewModel::resumeAllDownloads,
            )
        }
        item { Spacer(Modifier.height(24.dp)); Text("Available offline", style = MaterialTheme.typography.titleMedium) }
        val completed = state.allItems.filter { it.item.downloadStatus == DownloadStatus.DOWNLOADED }
        items(completed.size) { index ->
            val item = completed[index].item
            TextButton(onClick = { onItemClick(item.id) }) { Text(item.title) }
        }
    }
}
