package com.forgeandfable.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.forgeandfable.data.download.DownloadNetworkPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.download.DownloadActivityStore
import com.forgeandfable.domain.download.DownloadStatusPresenter
import com.forgeandfable.domain.download.downloadElapsedTimeMs
import com.forgeandfable.domain.model.DownloadStatus
import kotlinx.coroutines.delay

@Composable
fun DownloadStatusText(item: LibraryItemEntity) {
    val context = LocalContext.current
    val network = remember(context) { DownloadNetworkPolicy(context) }
    val allowMobileData by DownloadActivityStore.allowMobileData.collectAsStateWithLifecycle()
    val waiting = item.downloadStatus in setOf(DownloadStatus.QUEUED, DownloadStatus.WAITING)
    val networkReason by produceState<String?>(null, waiting, allowMobileData) {
        while (waiting) {
            value = when {
                !network.hasInternetConnection() -> "Waiting for an internet connection · resumes automatically"
                !allowMobileData && !network.isWifiConnected() -> "Waiting for Wi-Fi · resumes automatically"
                else -> null
            }
            delay(2_000L)
        }
        if (!waiting) value = null
    }
    val activities by DownloadActivityStore.activities.collectAsStateWithLifecycle()
    val activity = activities[item.id].takeIf { item.downloadStatus == DownloadStatus.DOWNLOADING }
    val now by produceState(downloadElapsedTimeMs(), activity != null) {
        while (activity != null) { value = downloadElapsedTimeMs(); delay(1_000) }
    }
    // Announce state transitions, not every byte/speed tick.
    Text(
        networkReason ?: DownloadStatusPresenter.message(item),
        style = MaterialTheme.typography.bodySmall,
        color = if (item.downloadStatus == DownloadStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    activity?.let { Text(it.label(now), style = MaterialTheme.typography.bodySmall) }
}
