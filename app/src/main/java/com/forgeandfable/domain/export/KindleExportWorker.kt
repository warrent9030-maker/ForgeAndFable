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

        private const val PROGRESS_TOTAL = "progress_total"
        private const val PROGRESS_PROCESSED = "progress_processed"
        private const val PROGRESS_FAILURES = "progress_failures"
        // Audit fix B2: ASCII control chars as field/record separators.
        // US (0x1F) and RS (0x1E) cannot appear in user-supplied titles
        // or developer-supplied reasons, so they survive any punctuation.
        private const val FIELD_SEP = "\u001F"
        private const val RECORD_SEP = "\u001E"
        private const val PROGRESS_WHITELIST_WARNING = "progress_whitelist_warning"
        private const val PROGRESS_STATE = "progress_state"

        private const val NOTIFICATION_CHANNEL = "kindle_export"
        private const val NOTIFICATION_ID = 0x4B1D

        /** Build a [KindleExportStatus] from a [WorkInfo] observation. */
        fun parseStatus(info: WorkInfo): KindleExportStatus? {
            val data = info.progress
            val total = data.getInt(PROGRESS_TOTAL, -1)
            if (total < 0) return null
            val processed = data.getInt(PROGRESS_PROCESSED, 0)
            val failuresJson = data.getString(PROGRESS_FAILURES) ?: "[]"
            val failures = parseFailures(failuresJson)
            val state = KindleExportStatus.State.valueOf(
                data.getString(PROGRESS_STATE) ?: KindleExportStatus.State.QUEUED.name
            )
            return KindleExportStatus(
                jobId = info.id.toString(),
                totalBooks = total,
                processedCount = processed,
                state = state,
                failures = failures,
                whitelistWarning = data.getBoolean(PROGRESS_WHITELIST_WARNING, false),
            )
        }

        private fun parseFailures(encoded: String): List<KindleExportStatus.BookFailure> {
            if (encoded == "[]" || encoded.isEmpty()) return emptyList()
            // Audit fix B2: was splitting on ',' which corrupted any failure
            // reason that contained a comma (e.g. "Conversion failed, retry
            // needed"). New format uses ASCII RS (0x1E) between records and
            // US (0x1F) between fields — control chars that don't appear in
            // user-supplied titles or developer-supplied reasons.
            return encoded.split(RECORD_SEP).mapNotNull { segment ->
                if (segment.isEmpty()) return@mapNotNull null
                val parts = segment.split(FIELD_SEP, limit = 3)
                if (parts.size == 3) {
                    KindleExportStatus.BookFailure(
                        bookId = parts[0].toLongOrNull() ?: 0L,
                        title = parts[1],
                        reason = parts[2],
                    )
                } else null
            }
        }
    }

    private val notificationManager = NotificationManagerCompat.from(applicationContext)

    override suspend fun doWork(): Result {
        val itemIds = inputData.getLongArray(KEY_ITEM_IDS)?.toList() ?: emptyList()
        val kindleEmail = inputData.getString(KEY_KINDLE_EMAIL) ?: return Result.failure()

        if (itemIds.isEmpty()) return Result.failure()

        setProgress(progressData(0, itemIds.size, emptyList(), KindleExportStatus.State.QUEUED))

        val dao = db.libraryItemDao()
        val items = itemIds.mapNotNull { dao.getById(it) }

        val failures = mutableListOf<KindleExportStatus.BookFailure>()
        val fileUris = mutableListOf<Uri>()

        setProgress(progressData(0, itemIds.size, emptyList(), KindleExportStatus.State.PREPARING))

        items.forEachIndexed { index, item ->
            when (val validation = validateItem(item)) {
                is Validation.Ok -> {
                    val uri = fileToShareUri(item.localFilePath)
                    if (uri != null) {
                        fileUris.add(uri)
                    } else {
                        failures.add(
                            KindleExportStatus.BookFailure(
                                bookId = item.id,
                                title = item.title,
                                reason = "File not found",
                            )
                        )
                    }
                }
                is Validation.Fail -> {
                    failures.add(
                        KindleExportStatus.BookFailure(
                            bookId = item.id,
                            title = item.title,
                            reason = validation.reason,
                        )
                    )
                }
            }
            setProgress(
                progressData(
                    processed = index + 1,
                    total = itemIds.size,
                    failures = failures,
                    state = KindleExportStatus.State.PREPARING,
                )
            )
        }

        if (fileUris.isEmpty()) {
            setProgress(
                progressData(
                    processed = items.size,
                    total = itemIds.size,
                    failures = failures,
                    state = KindleExportStatus.State.FAILED,
                )
            )
            return Result.failure(
                workDataOf("error" to "No valid files to export")
            )
        }

        setProgress(
            progressData(
                processed = items.size,
                total = itemIds.size,
                failures = failures,
                state = KindleExportStatus.State.SENDING,
            )
        )

        // Build the email intent and post a notification with a send action.
        val intent = buildEmailIntent(kindleEmail, fileUris, items)
        postSendNotification(items.size, failures.size, intent)

        val failureLog = failures.takeIf { it.isNotEmpty() }?.joinToString(",") {
            "${it.bookId}|${it.title}|${it.reason}"
        }
        val jobId = inputData.getString("job_id")
        if (failureLog != null && !jobId.isNullOrBlank()) {
            db.bulkExportJobDao().getById(jobId)?.let { existing ->
                db.bulkExportJobDao().update(
                    existing.copy(
                        failureLog = failureLog,
                        completedAt = System.currentTimeMillis(),
                    )
                )
            }
        }

        setProgress(
            progressData(
                processed = items.size,
                total = itemIds.size,
                failures = failures,
                // Audit fix B1: previous code returned DONE on both branches
                // so partially-failed exports silently reported success.
                state = if (failures.isEmpty()) KindleExportStatus.State.DONE
                        else KindleExportStatus.State.FAILED,
                whitelistWarning = true,
            )
        )

        return Result.success(
            workDataOf(
                "exported_count" to fileUris.size,
                "failure_count" to failures.size,
            )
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
        val file = File(path)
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
    ) {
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

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                NOTIFICATION_CHANNEL,
                "Kindle Export",
                android.app.NotificationManager.IMPORTANCE_HIGH,
            )
            notificationManager.createNotificationChannel(channel)
        }

        try {
            notificationManager.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS permission not granted on Android 13+;
            // the intent is still prepared and the job reports success.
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
        PROGRESS_FAILURES to failures.joinToString(RECORD_SEP) {
            "${it.bookId}$FIELD_SEP${it.title}$FIELD_SEP${it.reason}"
        },
        PROGRESS_STATE to state.name,
        PROGRESS_WHITELIST_WARNING to whitelistWarning,
    )

    private sealed class Validation {
        data object Ok : Validation()
        data class Fail(val reason: String) : Validation()
    }
}
