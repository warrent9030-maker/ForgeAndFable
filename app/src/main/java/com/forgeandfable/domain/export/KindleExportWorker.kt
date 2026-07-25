package com.forgeandfable.domain.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.BulkExportJobEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File

/**
 * WorkManager worker that prepares selected ebooks for Send-to-Kindle delivery.
 *
 * Because Android cannot reliably send email without user interaction,
 * this worker:
 * 1. Validates that each selected item is a downloaded ebook (AUDIOBOOKs are skipped).
 * 2. Gathers local file URIs via FileProvider.
 * 3. Posts a high-priority notification with a "Send" action.
 * 4. Tapping the action fires an email chooser with all files attached and the
 *    Kindle address pre-filled.
 *
 * Progress is reported back through [setProgress] so the UI can poll via
 * [WorkManager.getWorkInfoByIdLiveData] or Flow.
 */
@HiltWorker
class KindleExportWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val db: AppDatabase,
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_ITEM_IDS = "kindle_export_item_ids"
        const val KEY_KINDLE_EMAIL = "kindle_export_email"
        const val KEY_JOB_ID = "kindle_export_job_id"

        private const val PROGRESS_TOTAL = "progress_total"
        private const val PROGRESS_PROCESSED = "progress_processed"
        private const val PROGRESS_FAILURES = "progress_failures"
        private const val PROGRESS_WHITELIST_WARNING = "progress_whitelist_warning"
        private const val PROGRESS_STATE = "progress_state"

        private const val NOTIFICATION_CHANNEL = "kindle_export"
        private const val NOTIFICATION_ID = 0x4B1D

        /** Build a [KindleExportStatus] from a [WorkInfo] observation. */
        fun parseStatus(info: WorkInfo): KindleExportStatus? {
            val data = if (info.outputData.getInt(PROGRESS_TOTAL, -1) >= 0) {
                info.outputData
            } else {
                info.progress
            }
            val total = data.getInt(PROGRESS_TOTAL, -1)
            if (total < 0) return null
            val processed = data.getInt(PROGRESS_PROCESSED, 0)
            val failures = KindleFailureLogCodec.decode(data.getString(PROGRESS_FAILURES))
            val state = runCatching {
                KindleExportStatus.State.valueOf(
                    data.getString(PROGRESS_STATE) ?: KindleExportStatus.State.QUEUED.name,
                )
            }.getOrDefault(KindleExportStatus.State.QUEUED)
            return KindleExportStatus(
                jobId = info.id.toString(),
                totalBooks = total,
                processedCount = processed,
                state = state,
                failures = failures,
                whitelistWarning = data.getBoolean(PROGRESS_WHITELIST_WARNING, false),
            )
        }

    }

    private val notificationManager = NotificationManagerCompat.from(applicationContext)

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID)
        val itemIds = inputData.getLongArray(KEY_ITEM_IDS)?.toList() ?: emptyList()
        val kindleEmail = inputData.getString(KEY_KINDLE_EMAIL)

        if (itemIds.isEmpty() || kindleEmail.isNullOrBlank()) {
            val reason = if (itemIds.isEmpty()) "No books selected" else "Kindle email missing"
            val failures = listOf(KindleExportStatus.BookFailure(0L, "Export", reason))
            persistJobState(jobId, KindleExportStatus.State.FAILED, failures, terminal = true)
            return Result.failure(
                progressData(0, itemIds.size, failures, KindleExportStatus.State.FAILED),
            )
        }

        setProgress(progressData(0, itemIds.size, emptyList(), KindleExportStatus.State.QUEUED))
        persistJobState(jobId, KindleExportStatus.State.PREPARING, emptyList())

        val dao = db.libraryItemDao()
        val failures = mutableListOf<KindleExportStatus.BookFailure>()
        val fileUris = mutableListOf<Uri>()
        val itemsToSend = mutableListOf<LibraryItemEntity>()

        setProgress(progressData(0, itemIds.size, emptyList(), KindleExportStatus.State.PREPARING))

        itemIds.forEachIndexed { index, itemId ->
            val item = dao.getById(itemId)
            if (item == null) {
                failures += KindleExportStatus.BookFailure(
                    bookId = itemId,
                    title = "Book $itemId",
                    reason = "Book was removed before export",
                )
            } else {
                when (val validation = validateItem(item)) {
                    is Validation.Ok -> {
                        val uri = fileToShareUri(item.localFilePath)
                        if (uri != null) {
                            fileUris += uri
                            itemsToSend += item
                        } else {
                            failures += KindleExportStatus.BookFailure(
                                bookId = item.id,
                                title = item.title,
                                reason = "File not found",
                            )
                        }
                    }
                    is Validation.Fail -> {
                        failures += KindleExportStatus.BookFailure(
                            bookId = item.id,
                            title = item.title,
                            reason = validation.reason,
                        )
                    }
                }
            }
            setProgress(
                progressData(
                    processed = index + 1,
                    total = itemIds.size,
                    failures = failures,
                    state = KindleExportStatus.State.PREPARING,
                ),
            )
        }

        if (fileUris.isEmpty()) {
            setProgress(
                progressData(
                    processed = itemIds.size,
                    total = itemIds.size,
                    failures = failures,
                    state = KindleExportStatus.State.FAILED,
                ),
            )
            persistJobState(jobId, KindleExportStatus.State.FAILED, failures, terminal = true)
            return Result.failure(
                progressData(itemIds.size, itemIds.size, failures, KindleExportStatus.State.FAILED),
            )
        }

        persistJobState(jobId, KindleExportStatus.State.SENDING, failures)
        setProgress(
            progressData(
                processed = itemIds.size,
                total = itemIds.size,
                failures = failures,
                state = KindleExportStatus.State.SENDING,
            ),
        )

        val intent = buildEmailIntent(kindleEmail, fileUris, itemsToSend)
        if (!postSendNotification(itemIds.size, failures.size, intent)) {
            itemsToSend.forEach { item ->
                failures += KindleExportStatus.BookFailure(
                    item.id,
                    item.title,
                    "Enable notifications to open the prepared Kindle email",
                )
            }
            persistJobState(jobId, KindleExportStatus.State.FAILED, failures, terminal = true)
            setProgress(progressData(itemIds.size, itemIds.size, failures, KindleExportStatus.State.FAILED))
            return Result.failure(
                progressData(itemIds.size, itemIds.size, failures, KindleExportStatus.State.FAILED),
            )
        }

        val terminalState = if (failures.isEmpty()) {
            KindleExportStatus.State.DONE
        } else {
            KindleExportStatus.State.FAILED
        }
        persistJobState(jobId, terminalState, failures, terminal = true)
        setProgress(
            progressData(
                processed = itemIds.size,
                total = itemIds.size,
                failures = failures,
                state = terminalState,
                whitelistWarning = true,
            ),
        )

        return Result.success(
            progressData(
                itemIds.size,
                itemIds.size,
                failures,
                terminalState,
                whitelistWarning = true,
            ),
        )
    }

    private suspend fun persistJobState(
        jobId: String?,
        state: KindleExportStatus.State,
        failures: List<KindleExportStatus.BookFailure>,
        terminal: Boolean = false,
    ) {
        if (jobId.isNullOrBlank()) return
        val jobDao = db.bulkExportJobDao()
        val existing = jobDao.getById(jobId) ?: return
        val now = System.currentTimeMillis()
        jobDao.update(
            existing.copy(
                status = BulkExportJobEntity.Status.valueOf(state.name).name,
                updatedAt = now,
                completedAt = if (terminal) now else existing.completedAt,
                failureLog = failures.takeIf { it.isNotEmpty() }
                    ?.let(KindleFailureLogCodec::encode),
            ),
        )
    }

    private fun validateItem(item: LibraryItemEntity): Validation {
        if (item.mediaType != MediaType.EBOOK) {
            return Validation.Fail("Audiobooks cannot be sent to Kindle")
        }
        if (item.localFilePath.isNullOrBlank()) {
            return Validation.Fail("Not downloaded to device")
        }
        if (!File(item.localFilePath).exists()) {
            return Validation.Fail("File missing on device")
        }
        val supported = item.format == MediaFormat.EPUB || item.format == MediaFormat.PDF
        if (!supported) {
            return Validation.Fail("Format ${item.format} not supported (use EPUB or PDF)")
        }
        return Validation.Ok
    }

    private fun fileToShareUri(path: String?): Uri? {
        val safePath = path?.takeIf { it.isNotBlank() } ?: return null
        val file = File(safePath)
        if (!file.exists()) return null
        return try {
            FileProvider.getUriForFile(
                applicationContext,
                "${applicationContext.packageName}.fileprovider",
                file,
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun buildEmailIntent(
        email: String,
        uris: List<Uri>,
        items: List<LibraryItemEntity>,
    ): Intent {
        val subject = if (items.size == 1) {
            "Convert: ${items.first().title}"
        } else {
            "Convert: ${items.size} books"
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return Intent.createChooser(intent, "Send to Kindle").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun postSendNotification(
        total: Int,
        failureCount: Int,
        sendIntent: Intent,
    ): Boolean {
        if (!notificationManager.areNotificationsEnabled()) return false
        val pendingIntent = android.app.PendingIntent.getActivity(
            applicationContext,
            0,
            sendIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(applicationContext, NOTIFICATION_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_send)
            .setContentTitle("Kindle export ready")
            .setContentText(
                if (failureCount == 0) {
                    "$total book(s) ready to send. Tap to open email app."
                } else {
                    "${total - failureCount}/$total ready. Tap to send."
                }
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        val channel = android.app.NotificationChannel(
            NOTIFICATION_CHANNEL,
            "Kindle Export",
            android.app.NotificationManager.IMPORTANCE_HIGH,
        )
        notificationManager.createNotificationChannel(channel)

        return try {
            notificationManager.notify(NOTIFICATION_ID, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun progressData(
        processed: Int,
        total: Int,
        failures: List<KindleExportStatus.BookFailure>,
        state: KindleExportStatus.State,
        whitelistWarning: Boolean = false,
    ): Data = workDataOf(
        PROGRESS_TOTAL to total,
        PROGRESS_PROCESSED to processed,
        PROGRESS_FAILURES to KindleFailureLogCodec.encode(failures),
        PROGRESS_STATE to state.name,
        PROGRESS_WHITELIST_WARNING to whitelistWarning,
    )

    private sealed class Validation {
        data object Ok : Validation()
        data class Fail(val reason: String) : Validation()
    }
}
