package com.forgeandfable.data.opds

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.forgeandfable.R
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.localimport.ImportLocalFilesUseCase
import com.forgeandfable.data.repository.LibraryRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException
import java.net.UnknownServiceException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

/**
 * Downloads one book from an OPDS catalogue and imports it like a file the
 * user picked: same copy into app storage, same metadata, cover and duplicate
 * check. The downloaded file itself is temporary.
 */
@HiltWorker
class OpdsDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val catalogues: OpdsCatalogueStore,
    private val opdsClient: OpdsClient,
    private val importLocalFiles: ImportLocalFilesUseCase,
    private val libraryRepository: LibraryRepository,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val catalogue = inputData.getString(KEY_CATALOGUE_ID)?.let { catalogues.get(it) }
            ?: return failure("This catalogue has been removed.")
        val url = inputData.getString(KEY_URL) ?: return failure(GENERIC_FAILURE)
        val extension = inputData.getString(KEY_EXTENSION) ?: return failure(GENERIC_FAILURE)
        val title = inputData.getString(KEY_TITLE).orEmpty().ifBlank { "Book" }
        val author = inputData.getString(KEY_AUTHOR).orEmpty()

        // Refused when the app is in the background on Android 12+; the
        // download still runs, only without its notification.
        runCatching { setForeground(foregroundInfo(title, 0)) }
        var lastPercent = 0
        val downloader = AppStorageDownloader(File(applicationContext.cacheDir, DOWNLOAD_DIR), opdsClient.httpClient(catalogue))
        val path = downloader.downloadToAppStorage(
            url = url,
            // A file without its own metadata is named from this, as an import would be.
            fileNameHint = if (author.isBlank()) "$title.$extension" else "$title by $author.$extension",
            onProgress = { fraction ->
                val percent = (fraction * 100).toInt().coerceIn(0, 100)
                if (percent != lastPercent) {
                    lastPercent = percent
                    setProgressAsync(workDataOf(KEY_PROGRESS to fraction))
                    runCatching { setForegroundAsync(foregroundInfo(title, percent)) }
                }
            },
        ).getOrElse { error -> return failure(downloadError(error)) }

        val file = File(path)
        try {
            val summary = importLocalFiles(listOf(Uri.fromFile(file)))
            val itemId = summary.itemIds.firstOrNull()
                ?: return failure(summary.failures.firstOrNull()?.substringAfter(": ") ?: "The book couldn't be added to your library.")
            inputData.getString(KEY_SUMMARY)?.takeIf(String::isNotBlank)?.let { description ->
                libraryRepository.getById(itemId)
                    ?.takeIf { it.description.isBlank() }
                    ?.let { libraryRepository.update(it.copy(description = description)) }
            }
            return Result.success(workDataOf(KEY_ITEM_ID to itemId))
        } finally {
            file.delete()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(inputData.getString(KEY_TITLE).orEmpty().ifBlank { "Book" }, 0)

    private fun failure(message: String) = Result.failure(workDataOf(KEY_ERROR to message))

    private fun foregroundInfo(title: String, percent: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Catalogue downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress while books download from your OPDS catalogues"
                setSound(null, null)
                enableVibration(false)
            },
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Downloading $title")
            .setContentText(if (percent == 0) "Starting" else "$percent% complete")
            .setProgress(100, percent, percent == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        val notificationId = NOTIFICATION_ID_BASE + (id.hashCode() and 0xFFF)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        internal const val KEY_CATALOGUE_ID = "opds_catalogue_id"
        internal const val KEY_URL = "opds_url"
        internal const val KEY_EXTENSION = "opds_extension"
        internal const val KEY_TITLE = "opds_title"
        internal const val KEY_AUTHOR = "opds_author"
        internal const val KEY_SUMMARY = "opds_summary"
        internal const val KEY_PROGRESS = "opds_progress"
        internal const val KEY_ITEM_ID = "opds_item_id"
        internal const val KEY_ERROR = "opds_error"
        private const val DOWNLOAD_DIR = "opds-downloads"
        private const val CHANNEL_ID = "opds_downloads"
        private const val NOTIFICATION_ID_BASE = 32_000
        private const val GENERIC_FAILURE = "The download failed. Try again."

        /** What went wrong, in words; never the URL, which can carry a key. */
        internal fun downloadError(error: Throwable): String {
            val status = HTTP_STATUS.find(error.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            return when {
                status == 401 || status == 403 -> OpdsError.AUTH_FAILED.message
                status == 404 || status == 410 -> "The catalogue no longer has this file."
                status != null -> OpdsError.SERVER.message
                error is UnknownServiceException || error is NotHomeNetworkException || error is RefusedRedirectException ->
                    OpdsError.HTTPS_REQUIRED.message
                error is SSLException -> OpdsError.INSECURE.message
                error is IOException -> OpdsError.UNREACHABLE.message
                else -> GENERIC_FAILURE
            }
        }

        private val HTTP_STATUS = Regex("""HTTP (\d{3})""")
    }
}

/** What a catalogue download is doing, for the book page. */
sealed interface OpdsDownloadState {
    data object Idle : OpdsDownloadState
    data object Waiting : OpdsDownloadState
    data class Running(val progress: Float) : OpdsDownloadState
    data class Done(val itemId: Long) : OpdsDownloadState
    data class Failed(val message: String) : OpdsDownloadState
}

@Singleton
class OpdsDownloads @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userSettingsDao: UserSettingsDao,
    private val libraryRepository: LibraryRepository,
) {
    private val workManager by lazy { WorkManager.getInstance(context) }

    suspend fun start(catalogue: OpdsCatalogue, entry: OpdsEntry, acquisition: OpdsAcquisition) {
        val allowMobileData = userSettingsDao.get()?.allowMobileDataDownloads == true
        val request = OneTimeWorkRequestBuilder<OpdsDownloadWorker>()
            .setInputData(
                workDataOf(
                    OpdsDownloadWorker.KEY_CATALOGUE_ID to catalogue.id,
                    OpdsDownloadWorker.KEY_URL to acquisition.url,
                    OpdsDownloadWorker.KEY_EXTENSION to acquisition.format.name.lowercase(),
                    OpdsDownloadWorker.KEY_TITLE to entry.title.take(MAX_TEXT),
                    OpdsDownloadWorker.KEY_AUTHOR to entry.authorLine.take(MAX_TEXT),
                    OpdsDownloadWorker.KEY_SUMMARY to entry.summary?.take(MAX_SUMMARY),
                ),
            )
            // The same Wi-Fi rule as every other download.
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
                    .build(),
            )
            .build()
        workManager.enqueueUniqueWork(workName(catalogue, acquisition), ExistingWorkPolicy.REPLACE, request)
    }

    fun observe(catalogue: OpdsCatalogue, acquisition: OpdsAcquisition): Flow<OpdsDownloadState> =
        workManager.getWorkInfosForUniqueWorkFlow(workName(catalogue, acquisition)).map { infos ->
            val info = infos.lastOrNull() ?: return@map OpdsDownloadState.Idle
            when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> OpdsDownloadState.Waiting
                WorkInfo.State.RUNNING -> OpdsDownloadState.Running(info.progress.getFloat(OpdsDownloadWorker.KEY_PROGRESS, 0f))
                // A book removed from the library since can be downloaded again.
                WorkInfo.State.SUCCEEDED -> info.outputData.getLong(OpdsDownloadWorker.KEY_ITEM_ID, 0L)
                    .takeIf { it > 0L && libraryRepository.getById(it) != null }
                    ?.let(OpdsDownloadState::Done)
                    ?: OpdsDownloadState.Idle
                WorkInfo.State.FAILED -> OpdsDownloadState.Failed(
                    info.outputData.getString(OpdsDownloadWorker.KEY_ERROR) ?: "The download failed. Try again.",
                )
                WorkInfo.State.CANCELLED -> OpdsDownloadState.Idle
            }
        }

    /** Hashed, so the link (and any key in it) isn't stored in WorkManager's tables as a name. */
    private fun workName(catalogue: OpdsCatalogue, acquisition: OpdsAcquisition): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${catalogue.id}\n${acquisition.url}".toByteArray())
            .joinToString("") { "%02x".format(it) }
        return "opds_download_$digest"
    }

    private companion object {
        const val MAX_TEXT = 300
        const val MAX_SUMMARY = 4_000
    }
}
