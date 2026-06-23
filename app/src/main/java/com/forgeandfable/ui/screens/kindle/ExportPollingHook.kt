package com.forgeandfable.ui.screens.kindle

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.forgeandfable.domain.export.BulkExportApi
import com.forgeandfable.domain.export.KindleExportStatus
import com.forgeandfable.domain.export.exportPollingFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Compose hook that polls [BulkExportApi.getExportStatus] every 2 seconds
 * while the composition is in the STARTED lifecycle state.
 *
 * Usage:
 * ```kotlin
 * val status by rememberExportPolling(jobId = "abc-123", api = bulkExportApi)
 * KindleExportProgressCard(
 *     status = status,
 *     onDismiss = { ... },
 *     onRetry = { ... },
 *     onOpenSettings = { ... },
 * )
 * ```
 *
 * Polling automatically:
 * - Starts when the screen becomes visible (lifecycle STARTED)
 * - Pauses when the screen is backgrounded
 * - Stops when the job reaches a terminal state (DONE or FAILED)
 *
 * @param jobId The export job identifier.
 * @param api [BulkExportApi] instance (usually injected via Hilt).
 * @param intervalMillis Poll interval in milliseconds (default 2 000).
 * @return [State] containing the latest [KindleExportStatus] or null.
 */
@Composable
fun rememberExportPolling(
    jobId: String?,
    api: BulkExportApi,
    intervalMillis: Long = 2_000L,
): State<KindleExportStatus?> {
    val lifecycleOwner = LocalLifecycleOwner.current

    val flow = remember(jobId, api, intervalMillis) {
        if (jobId == null) return@remember emptyFlow()

        exportPollingFlow(
            jobId = jobId,
            intervalMillis = intervalMillis,
            fetch = { id -> api.getExportStatus(id) },
        ).lifecycleAware(lifecycleOwner.lifecycle)
    }

    return flow.collectAsState(initial = null)
}

/**
 * Restricts a [Flow] collection to when the [lifecycle] is at least [Lifecycle.State.STARTED].
 *
 * This prevents wasted polling when the user backgrounds the app.
 */
private fun <T> Flow<T>.lifecycleAware(lifecycle: Lifecycle): Flow<T> = kotlinx.coroutines.flow.flow {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        this@lifecycleAware.collect { emit(it) }
    }
}
