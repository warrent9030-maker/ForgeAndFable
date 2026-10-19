@file:OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)

package com.forgeandfable.data.download

import android.content.Context
import com.forgeandfable.data.storage.ManagedStorageRoots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.job
import java.io.FileOutputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.util.UUID
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

class AppStorageDownloader(
    private val downloadsDir: File,
    private val httpClient: OkHttpClient,
) {
    /** App-owned directory used for completed and temporary download files. */
    val managedDownloadsDirectory: File get() = downloadsDir
    private val activeTemporaryFiles = ConcurrentHashMap.newKeySet<String>()
    private val storageLock = Any()

    constructor(context: Context, httpClient: OkHttpClient) : this(
        downloadsDir = ManagedStorageRoots.downloads(context.filesDir),
        httpClient = httpClient,
    )

    suspend fun downloadToAppStorage(
        url: String,
        fileNameHint: String,
        bearerToken: String? = null,
        transferIdentity: String? = null,
        onTransfer: (TransferProgress) -> Unit = {},
        onProgress: (Float) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseFileName = DownloadFilePolicy.sanitizeFileName(fileNameHint)
        downloadsDir.mkdirs()
        val transferKey = transferIdentity?.takeIf { it.isNotBlank() }
        val temporaryFile = transferKey?.let { File(downloadsDir, ".${digest(it)}.part") }
            ?: File(downloadsDir, ".$baseFileName.${UUID.randomUUID()}.part")
        val metadataFile = transferKey?.let { File(downloadsDir, "${temporaryFile.name}.meta") }
        // Retry transient failures (a flaky debrid CDN, a connection reset, a slow first
        // byte) so the user rarely has to tap Retry for a momentary blip. Non-transient
        // failures (4xx that aren't rate-limits) surface immediately. Every attempt writes to
        // the same private temporary file; the final destination is touched only after a
        // non-empty response has completed and is atomically committed.
        var lastError: Throwable? = null
        synchronized(storageLock) {
            if (!activeTemporaryFiles.add(temporaryFile.absolutePath)) {
                return@withContext Result.failure(IllegalStateException("Transfer is already active"))
            }
        }
        try {
            for (attempt in 0 until MAX_HTTP_ATTEMPTS) {
                if (attempt > 0) delay(DownloadAttemptPolicy.backoffMillis(attempt))
                if (transferKey == null) temporaryFile.delete()
                val result = try {
                    onTransfer(TransferProgress(temporaryFile.length(), null, restarting = attempt > 0))
                    performDownload(url, temporaryFile, metadataFile, bearerToken, onProgress, onTransfer)
                    Result.success(Unit)
                } catch (cancelled: CancellationException) {
                    // A progress callback also uses CancellationException to report the
                    // notification's per-item Cancel action. Preserve true structured
                    // coroutine cancellation, but return user-requested item cancellation
                    // to the caller so it can persist the CANCELLED/NONE download state.
                    currentCoroutineContext().ensureActive()
                    Result.failure(cancelled)
                } catch (error: Throwable) {
                    currentCoroutineContext().ensureActive()
                    Result.failure(error)
                }
                if (result.isSuccess) {
                    try {
                        currentCoroutineContext().ensureActive()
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
            // Stable transfers retain bytes and validator metadata for pause/process death.
            // Anonymous one-shot transfers retain the historical cleanup behavior.
            synchronized(storageLock) {
                if (transferKey == null) temporaryFile.delete()
                if (!temporaryFile.exists()) metadataFile?.delete()
                activeTemporaryFiles -= temporaryFile.absolutePath
            }
        }
    }

    fun discardPartialForIdentity(transferIdentity: String): Int = synchronized(storageLock) {
        val part = File(downloadsDir, ".${digest(transferIdentity)}.part")
        if (part.absolutePath in activeTemporaryFiles) return@synchronized 0
        listOf(part, File(downloadsDir, "${part.name}.meta"), File(downloadsDir, "${part.name}.meta.tmp"))
            .count { it.isFile && it.delete() }
    }

    private suspend fun performDownload(
        url: String,
        targetFile: File,
        metadataFile: File?,
        bearerToken: String?,
        onProgress: (Float) -> Unit,
        onTransfer: (TransferProgress) -> Unit,
    ) {
        val context = currentCoroutineContext()
        context.ensureActive()
        val existingLength = targetFile.length()
        val storedValidator = metadataFile?.takeIf { it.isFile && it.length() <= 4096 }
            ?.readLines()?.firstOrNull { it.startsWith("validator=") }
            ?.substringAfter("validator=")?.let(::validValidator)
        val rangeRequested = existingLength > 0L && storedValidator != null
        val builder = Request.Builder().url(url)
            .header("User-Agent", "ForgeAndFable/1.0")
            // Compressed wire offsets are not file offsets; request the identity representation.
            .header("Accept-Encoding", "identity")
        if (!bearerToken.isNullOrBlank()) builder.header("Authorization", "Bearer $bearerToken")
        if (rangeRequested) {
            builder.header("Range", "bytes=$existingLength-")
            builder.header("If-Range", storedValidator!!)
        }
        val call = httpClient.newCall(builder.build())
        val cancellation = context.job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
            if (cause != null) call.cancel()
        }
        try {
            // Already on IO. Keep execute and response ownership in the same scope so a
            // cancelled dispatcher handoff cannot lose a response between execute and use.
            call.execute().use { response ->
                context.ensureActive()
                val validator = response.header("ETag")?.let(::strongEtag)
                    ?: response.header("Last-Modified")?.let(::httpDate)
                fun restart(reason: String): Nothing {
                    metadataFile?.delete()
                    if (targetFile.exists() && !targetFile.delete()) throw java.io.IOException("Cannot reset partial download")
                    throw java.io.IOException(reason)
                }
                if (response.code == 416) {
                    val total = Regex("bytes \\*/(\\d+)").matchEntire(response.header("Content-Range").orEmpty())
                        ?.groupValues?.get(1)?.toLongOrNull()
                    if (rangeRequested && total == existingLength && validator == storedValidator &&
                        DownloadFilePolicy.isValidCompletedFile(targetFile)) {
                        onProgress(1f)
                        return
                    }
                    restart("Download range no longer matches; restarting transfer")
                }
                if (!response.isSuccessful) {
                    // Provider bodies can be arbitrarily large and contain signed URLs.
                    throw IllegalStateException("Download failed: HTTP ${response.code}")
                }
                if (response.code != 200 && response.code != 206) {
                    throw IllegalStateException("Unexpected download response: HTTP ${response.code}")
                }
                if (response.header("Content-Encoding")?.let { !it.equals("identity", true) } == true) {
                    restart("Download returned an encoded byte representation")
                }
                val body = response.body ?: throw IllegalStateException("Empty download body")
                val bodyLength = body.contentLength().takeIf { it >= 0L }
                var expectedTotal = bodyLength
                var expectedBody = bodyLength
                val append = response.code == 206
                if (append) {
                    val match = Regex("bytes (\\d+)-(\\d+)/(\\d+)")
                        .matchEntire(response.header("Content-Range").orEmpty())
                    val start = match?.groupValues?.get(1)?.toLongOrNull()
                    val end = match?.groupValues?.get(2)?.toLongOrNull()
                    val total = match?.groupValues?.get(3)?.toLongOrNull()
                    if (!rangeRequested || validator != storedValidator || start != existingLength ||
                        end == null || total == null || total <= existingLength || end < existingLength || end != total - 1L) {
                        restart("Download returned a mismatched byte range")
                    }
                    expectedTotal = total
                    expectedBody = total - existingLength
                    if (bodyLength != null && bodyLength != expectedBody) restart("Download range length is inconsistent")
                }
                // Remove old metadata BEFORE truncation. A process death at any point
                // must never pair an old representation's bytes with a new validator.
                if (!append) metadataFile?.delete()
                FileOutputStream(targetFile, append).use { output ->
                    if (!append && metadataFile != null && validator != null) {
                        writeValidator(metadataFile, validator)
                    }
                    body.byteStream().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var received = 0L
                        while (true) {
                            context.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (expectedBody != null && received > expectedBody - read) {
                                restart("Download body exceeded its declared length")
                            }
                            output.write(buffer, 0, read)
                            received += read
                            val downloaded = received + if (append) existingLength else 0L
                            onTransfer(TransferProgress(downloaded, expectedTotal))
                            onProgress(expectedTotal?.takeIf { it > 0 }?.let {
                                (downloaded.toDouble() / it).toFloat().coerceIn(0f, 1f)
                            } ?: 0f)
                        }
                        if (expectedBody != null && received != expectedBody) {
                            throw java.io.IOException("Download body ended before the declared length")
                        }
                    }
                    output.fd.sync()
                }
                context.ensureActive()
                if (!DownloadFilePolicy.isValidCompletedFile(targetFile)) throw IllegalStateException("Download returned an empty file")
                onProgress(1f)
            }
        } finally {
            cancellation.dispose()
        }
    }

    private fun writeValidator(metadataFile: File, validator: String) {
        val temporary = File(metadataFile.parentFile, "${metadataFile.name}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write("validator=$validator\n".toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            Files.move(temporary.toPath(), metadataFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } finally {
            temporary.delete()
        }
    }

    private fun strongEtag(value: String): String? = value.trim().takeIf {
        it.length in 2..2048 && it.startsWith('"') && it.endsWith('"') &&
            it.substring(1, it.lastIndex).none { c -> c == '"' || c.code < 0x21 || c.code == 0x7f }
    }

    private fun httpDate(value: String): String? = value.trim().takeIf {
        runCatching { java.time.ZonedDateTime.parse(it, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME) }.isSuccess
    }

    private fun validValidator(value: String): String? = strongEtag(value) ?: httpDate(value)

    /** Keeps resumable durable transfers and removes abandoned parts and sidecars. */
    fun cleanUpIncompleteDownloads(retainedTransferIdentities: Set<String> = emptySet()): Int = synchronized(storageLock) {
        if (!downloadsDir.isDirectory) return@synchronized 0
        val retainedSuffixes = retainedTransferIdentities.map { ".${digest(it)}.part" }.toSet()
        val deleted = downloadsDir.listFiles()
            .orEmpty()
            .filter {
                    it.isFile &&
                    it.name.startsWith(".") &&
                    it.name.endsWith(".part") &&
                    retainedSuffixes.none { suffix -> it.name.endsWith(suffix) } &&
                    it.absolutePath !in activeTemporaryFiles
            }
            .count {
                val deleted = it.delete()
                File(downloadsDir, "${it.name}.meta").delete()
                deleted
            }
        downloadsDir.listFiles().orEmpty().filter { file ->
            file.isFile && file.name.startsWith(".") &&
                (file.name.endsWith(".part.meta") || file.name.endsWith(".part.meta.tmp"))
        }.forEach { metadata ->
            val part = File(downloadsDir, metadata.name.removeSuffix(".tmp").removeSuffix(".meta"))
            if (part.absolutePath !in activeTemporaryFiles && (!part.exists() || metadata.name.endsWith(".tmp"))) metadata.delete()
        }
        deleted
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

        fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(24)
    }
}

/** Actual response bytes, including responses without Content-Length. */
data class TransferProgress(
    val bytesRead: Long,
    val totalBytes: Long?,
    val restarting: Boolean = false,
    val finalizing: Boolean = false,
)
