package com.forgeandfable.data.download

import android.content.Context
import com.forgeandfable.data.storage.ManagedStorageRoots
import com.forgeandfable.security.SensitiveDataRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class AppStorageDownloader(
    private val downloadsDir: File,
    private val httpClient: OkHttpClient,
) {
    /** App-owned directory used for completed and temporary download files. */
    val managedDownloadsDirectory: File get() = downloadsDir
    private val activeTemporaryFiles = ConcurrentHashMap.newKeySet<String>()

    constructor(context: Context, httpClient: OkHttpClient) : this(
        downloadsDir = ManagedStorageRoots.downloads(context.filesDir),
        httpClient = httpClient,
    )

    suspend fun downloadToAppStorage(
        url: String,
        fileNameHint: String,
        bearerToken: String? = null,
        onTransfer: (TransferProgress) -> Unit = {},
        onProgress: (Float) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseFileName = DownloadFilePolicy.sanitizeFileName(fileNameHint)
        downloadsDir.mkdirs()
        val temporaryFile = File(
            downloadsDir,
            ".$baseFileName.${UUID.randomUUID()}.part",
        )
        // Retry transient failures (a flaky debrid CDN, a connection reset, a slow first
        // byte) so the user rarely has to tap Retry for a momentary blip. Non-transient
        // failures (4xx that aren't rate-limits) surface immediately. Every attempt writes to
        // the same private temporary file; the final destination is touched only after a
        // non-empty response has completed and is atomically committed.
        var lastError: Throwable? = null
        activeTemporaryFiles += temporaryFile.absolutePath
        try {
            for (attempt in 0 until MAX_HTTP_ATTEMPTS) {
                if (attempt > 0) delay(DownloadAttemptPolicy.backoffMillis(attempt))
                temporaryFile.delete()
                val result = try {
                    onTransfer(TransferProgress(0L, null, restarting = attempt > 0))
                    performDownload(url, temporaryFile, bearerToken, onProgress, onTransfer)
                    Result.success(Unit)
                } catch (cancelled: CancellationException) {
                    // A progress callback also uses CancellationException to report the
                    // notification's per-item Cancel action. Preserve true structured
                    // coroutine cancellation, but return user-requested item cancellation
                    // to the caller so it can persist the CANCELLED/NONE download state.
                    currentCoroutineContext().ensureActive()
                    Result.failure(cancelled)
                } catch (error: Throwable) {
                    Result.failure(error)
                }
                if (result.isSuccess) {
                    try {
                        onTransfer(TransferProgress(temporaryFile.length(), temporaryFile.length(), finalizing = true))
                        val committedFile = commitCompletedFile(temporaryFile, baseFileName)
                        return@withContext Result.success(committedFile.absolutePath)
                    } catch (error: Throwable) {
                        lastError = error
                        break
                    }
                }
                val error = result.exceptionOrNull().also { lastError = it }
                // Stop early on permanent failures so we don't waste attempts on a broken URL.
                if (error != null && !DownloadAttemptPolicy.isTransientDownloadError(error)) {
                    break
                }
            }
            Result.failure(lastError ?: IllegalStateException("Download failed for ${url.redactedForDisplay()}"))
        } finally {
            // A cancelled process, permanent error, or failed rename must never leave a file
            // that looks playable to the library scanner.
            temporaryFile.delete()
            activeTemporaryFiles -= temporaryFile.absolutePath
        }
    }

    private fun performDownload(
        url: String,
        targetFile: File,
        bearerToken: String?,
        onProgress: (Float) -> Unit,
        onTransfer: (TransferProgress) -> Unit,
    ) {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "ForgeAndFable/1.0")

        if (!bearerToken.isNullOrBlank()) {
            requestBuilder.header("Authorization", "Bearer $bearerToken")
        }

        val request = requestBuilder.build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errorBody = response.body?.string()
                    ?.take(500)
                    ?.takeIf { it.isNotBlank() }
                    ?.let(SensitiveDataRedactor::redactMessage)
                val safeUrl = url.redactedForDisplay()
                val errorDetails = buildString {
                    append("Download failed for $safeUrl: HTTP ${response.code} ${response.message}")
                    if (errorBody != null) {
                        append(": ")
                        append(errorBody)
                    }
                }
                throw IllegalStateException(errorDetails)
            }
            val body = response.body ?: throw IllegalStateException("Empty download body")
            val contentLength = body.contentLength().takeIf { it > 0L }
            body.byteStream().use { input ->
                targetFile.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var downloaded = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onTransfer(TransferProgress(downloaded, contentLength))
                        if (contentLength != null) {
                            onProgress((downloaded.toFloat() / contentLength).coerceIn(0f, 1f))
                        } else {
                            // Unknown/chunked responses still need a cooperative callback so
                            // notification cancellation can stop the transfer before EOF.
                            onProgress(0f)
                        }
                    }
                }
            }
            if (!DownloadFilePolicy.isValidCompletedFile(targetFile)) {
                throw IllegalStateException("Download returned an empty file")
            }
            onProgress(1f)
        }
    }

    /** Removes remnants left when Android killed the process mid-transfer. */
    fun cleanUpIncompleteDownloads(): Int {
        if (!downloadsDir.isDirectory) return 0
        return downloadsDir.listFiles()
            .orEmpty()
            .filter {
                it.isFile &&
                    it.name.startsWith(".") &&
                    it.name.endsWith(".part") &&
                    it.absolutePath !in activeTemporaryFiles
            }
            .count { it.delete() }
    }

    /** Rolls back files committed by an incomplete multipart transfer. */
    fun cleanUpCompletedDownloads(paths: Iterable<String>): Int =
        ManagedDownloadCleanup.deleteManagedPaths(paths, downloadsDir)

    private fun commitCompletedFile(
        temporaryFile: File,
        baseFileName: String,
    ): File {
        if (!DownloadFilePolicy.isValidCompletedFile(temporaryFile)) {
            throw IllegalStateException("Download returned an empty file")
        }
        synchronized(commitLock) {
            // Two items can legitimately have the same title and reach this point together.
            // Choose and commit under one lock so each transfer receives a unique suffix.
            // The move intentionally uses no REPLACE_EXISTING option: preserving a completed
            // file is more important than atomicity on an OEM filesystem that lacks it.
            while (true) {
                val targetFile = DownloadFilePolicy.nextAvailableTargetForSafeName(
                    downloadsDir,
                    baseFileName,
                )
                try {
                    Files.move(temporaryFile.toPath(), targetFile.toPath())
                    return targetFile
                } catch (_: FileAlreadyExistsException) {
                    // An external scanner or another process won the name between the check
                    // and move. Recompute the suffix while still holding the commit lock.
                }
            }
        }
    }

    private fun String.redactedForDisplay(): String {
        val parsed = runCatching { URI(this) }.getOrNull()
            ?: return substringBefore('?').substringBefore('#')
        val scheme = parsed.scheme ?: return substringBefore('?').substringBefore('#')
        val authority = parsed.rawAuthority
            ?.substringAfterLast('@')
            ?: return "$scheme:${parsed.rawPath.orEmpty()}"
        val path = parsed.rawPath.orEmpty()
        val query = parsed.rawQuery?.let { "?<redacted>" }.orEmpty()
        return "$scheme://$authority$path$query"
    }

    private companion object {
        const val MAX_HTTP_ATTEMPTS = 3
        val commitLock = Any()
    }
}

/** Actual response bytes, including responses without Content-Length. */
data class TransferProgress(
    val bytesRead: Long,
    val totalBytes: Long?,
    val restarting: Boolean = false,
    val finalizing: Boolean = false,
)
