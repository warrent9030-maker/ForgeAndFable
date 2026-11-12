package com.forgeandfable.domain.export

import androidx.work.WorkInfo
import com.forgeandfable.security.SensitiveDataRedactor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Polls a WorkManager export job at a fixed interval and surfaces a
 * [KindleExportStatus] as a [StateFlow].
 *
 * This is the “hook” equivalent for the Android/Kotlin stack: callers
 * observe [status] in Compose (or any collector) and get real-time
 * updates as the job progresses.
 *
 * @param workId The WorkManager work ID returned when the job was enqueued.
 * @param workInfoProvider Suspended function that fetches the current [WorkInfo].
 *        In production this wraps `WorkManager.getWorkInfoByIdFlow`; in tests
 *        it can be faked.
 */
class KindleExportProgressPoller(
    private val workId: UUID,
    private val workInfoProvider: suspend (UUID) -> WorkInfo?,
    private val pollIntervalMs: Long = 2_000L,
) {
    private val _status = MutableStateFlow<KindleExportStatus?>(null)
    val status: StateFlow<KindleExportStatus?> = _status.asStateFlow()

    private var pollJob: Job? = null

    /** True while the poller is actively fetching updates. */
    val isPolling: Boolean
        get() = pollJob?.isActive == true

    /**
     * Start polling in the given [scope].
     *
     * Polling stops automatically once the job reaches a terminal state
     * (DONE or FAILED) — callers can call [stop] earlier if they want
     * to tear down the UI before that.
     */
    fun start(scope: CoroutineScope) {
        if (pollJob?.isActive == true) return

        pollJob = scope.launch {
            while (isActive) {
                val info = try {
                    workInfoProvider(workId)
                } catch (e: Exception) {
                    // Audit fix B24: was silently swallowed. Network /
                    // WorkManager exceptions here would silently kill the
                    // polling loop otherwise. Log and continue.
                    android.util.Log.w(
                        "KindleExportProgressPoller",
                        "WorkInfo poll failed for $workId: ${SensitiveDataRedactor.describeError(e)}",
                    )
                    null
                }

                if (info != null) {
                    val parsed = KindleExportWorker.parseStatus(info)
                    _status.value = parsed

                    // Auto-stop once we hit a terminal state
                    if (parsed?.isComplete == true) {
                        break
                    }
                }

                delay(pollIntervalMs)
            }
        }
    }

    /** Stop polling and clear the job reference. */
    fun stop() {
        pollJob?.cancel()
        pollJob = null
    }
}
