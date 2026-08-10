package com.forgeandfable.data.localimport

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.forgeandfable.R
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltWorker
class LocalImportWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val importLocalFiles: ImportLocalFilesUseCase,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val uris = inputData.getStringArray(KEY_URIS)
            ?.mapNotNull { value -> runCatching { Uri.parse(value) }.getOrNull() }
            .orEmpty()
        if (uris.isEmpty()) {
            return Result.failure(summaryData(LocalImportSummary(0, 0, listOf("No files were selected"))))
        }

        setForeground(createForegroundInfo(0f))
        return try {
            val summary = importLocalFiles(uris) { progress ->
                val value = progress.coerceIn(0f, 1f)
                setProgressAsync(workDataOf(KEY_PROGRESS to value))
                setForegroundAsync(createForegroundInfo(value))
            }
            Result.success(summaryData(summary))
        } catch (error: Throwable) {
            val message = error.message ?: "Import failed"
            if (runAttemptCount < MAX_RETRY_COUNT && error !is SecurityException) {
                Result.retry()
            } else {
                Result.failure(summaryData(LocalImportSummary(0, 0, listOf(message))))
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = createForegroundInfo(
        inputData.getFloat(KEY_PROGRESS, 0f),
    )

    private fun createForegroundInfo(progress: Float): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Local imports",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Progress while local books and audiobooks are imported"
                setSound(null, null)
                enableVibration(false)
            },
        )
        val percent = (progress.coerceIn(0f, 1f) * 100).toInt()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Importing local files")
            .setContentText(if (percent == 0) "Preparing files" else "$percent% complete")
            .setProgress(100, percent, percent == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        internal const val TAG = "local_file_import"
        internal const val KEY_URIS = "local_import_uris"
        internal const val KEY_PROGRESS = "local_import_progress"
        private const val KEY_IMPORTED = "local_import_imported"
        private const val KEY_DUPLICATES = "local_import_duplicates"
        private const val KEY_FAILURES = "local_import_failures"
        private const val CHANNEL_ID = "local_imports"
        private const val NOTIFICATION_ID = 31_042
        private const val MAX_RETRY_COUNT = 2
        private const val MAX_OUTPUT_FAILURE_CHARS = 6_000

        fun progress(info: WorkInfo): Float = when {
            info.state.isFinished -> 1f
            else -> info.progress.getFloat(KEY_PROGRESS, 0f).coerceIn(0f, 1f)
        }

        fun summary(info: WorkInfo): LocalImportSummary? {
            if (!info.state.isFinished) return null
            val data = info.outputData
            val failures = data.getStringArray(KEY_FAILURES)?.toList().orEmpty()
            if (info.state == WorkInfo.State.CANCELLED && failures.isEmpty()) {
                return LocalImportSummary(0, 0, listOf("Import was cancelled"))
            }
            if (info.state == WorkInfo.State.FAILED && failures.isEmpty()) {
                return LocalImportSummary(0, 0, listOf("Import failed"))
            }
            return LocalImportSummary(
                importedCount = data.getInt(KEY_IMPORTED, 0),
                duplicateCount = data.getInt(KEY_DUPLICATES, 0),
                failures = failures,
            )
        }

        internal fun inputData(uriStrings: List<String>): Data =
            workDataOf(KEY_URIS to uriStrings.distinct().toTypedArray())

        private fun summaryData(summary: LocalImportSummary): Data {
            var remaining = MAX_OUTPUT_FAILURE_CHARS
            val failures = summary.failures.mapNotNull { failure ->
                if (remaining <= 0) return@mapNotNull null
                failure.take(remaining).also { remaining -= it.length }
            }
            return workDataOf(
                KEY_IMPORTED to summary.importedCount,
                KEY_DUPLICATES to summary.duplicateCount,
                KEY_FAILURES to failures.toTypedArray(),
            )
        }
    }
}

@Singleton
class LocalImportScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val workManager by lazy { WorkManager.getInstance(context) }
    private val enqueueMutex = Mutex()

    suspend fun schedule(uris: List<Uri>): kotlin.Result<UUID> {
        val uriStrings = uris.map(Uri::toString).filter(String::isNotBlank).distinct()
        if (uriStrings.isEmpty()) return kotlin.Result.failure(IllegalArgumentException("No files were selected"))

        uriStrings.forEach { value -> persistReadPermission(Uri.parse(value)) }
        val input = runCatching { LocalImportWorker.inputData(uriStrings) }
            .getOrElse { return kotlin.Result.failure(IllegalArgumentException("Too many files were selected", it)) }
        val uniqueName = uniqueWorkName(uriStrings)

        return enqueueMutex.withLock {
            val active = workManager.getWorkInfosForUniqueWork(uniqueName).await()
                .firstOrNull { !it.state.isFinished }
            if (active != null) {
                remember(active.id)
                return@withLock kotlin.Result.success(active.id)
            }

            val request = OneTimeWorkRequestBuilder<LocalImportWorker>()
                .setInputData(input)
                .addTag(LocalImportWorker.TAG)
                .build()
            runCatching {
                workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request).result.await()
                remember(request.id)
                request.id
            }
        }
    }

    fun observe(workId: UUID) = workManager.getWorkInfoByIdFlow(workId)

    fun lastWorkId(): UUID? = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        .getString(KEY_LAST_WORK_ID, null)
        ?.let { value -> runCatching { UUID.fromString(value) }.getOrNull() }

    private fun remember(workId: UUID) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_WORK_ID, workId.toString())
            .apply()
    }

    private fun persistReadPermission(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    companion object {
        private const val WORK_PREFIX = "local_file_import_"
        private const val PREFERENCES = "local_import_work"
        private const val KEY_LAST_WORK_ID = "last_work_id"

        internal fun uniqueWorkName(uriStrings: List<String>): String {
            val canonical = uriStrings.distinct().sorted().joinToString("\n")
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(canonical.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
            return WORK_PREFIX + digest
        }
    }
}
