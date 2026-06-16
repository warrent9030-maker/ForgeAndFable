package com.forgeandfable.data.download

import android.content.Context
import com.forgeandfable.domain.model.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI

class AppStorageDownloader(
    private val context: Context,
    private val httpClient: OkHttpClient,
) {

    suspend fun downloadToAppStorage(
        url: String,
        fileNameHint: String,
        bearerToken: String? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        val targetFile = createTargetFile(fileNameHint)
        // Retry transient failures (a flaky debrid CDN, a connection reset, a slow first
        // byte) so the user rarely has to tap Retry for a momentary blip. Non-transient
        // failures (4xx that aren't rate-limits) surface immediately. Each attempt starts a
        // fresh file, so a partial write from a failed attempt is fully overwritten.
        var lastError: Throwable? = null
        for (attempt in 0 until MAX_HTTP_ATTEMPTS) {
            if (attempt > 0) delay(DownloadAttemptPolicy.backoffMillis(attempt))
            val result = runCatching { performDownload(url, targetFile, bearerToken, onProgress) }
            if (result.isSuccess) {
                return@withContext Result.success(targetFile.absolutePath)
            }
            val error = result.exceptionOrNull().also { lastError = it }
            // Stop early on permanent failures so we don't waste attempts on a broken URL.
            if (error != null && !DownloadAttemptPolicy.isTransientDownloadError(error)) {
                break
            }
        }
        Result.failure(lastError ?: IllegalStateException("Download failed for $url"))
    }

    private fun performDownload(
        url: String,
        targetFile: File,
        bearerToken: String?,
        onProgress: (Float) -> Unit,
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
                        if (contentLength != null) {
                            onProgress((downloaded.toFloat() / contentLength).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            onProgress(1f)
        }
    }

    private fun createTargetFile(fileNameHint: String): File {
        val safeName = fileNameHint
            .replace(Regex("""[^\w\-.]+"""), "_")
            .trim('_')
            .ifBlank { "download" }
        val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
        return File(downloadsDir, safeName)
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
    }
}

