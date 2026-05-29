package com.forgeandfable.data.download

import android.content.Context
import com.forgeandfable.domain.model.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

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
        runCatching {
            val targetFile = createTargetFile(fileNameHint)
            val requestBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", "ForgeAndFable/1.0")

            if (!bearerToken.isNullOrBlank()) {
                requestBuilder.header("Authorization", "Bearer $bearerToken")
            }

            val request = requestBuilder
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string()
                        ?.take(500)
                        ?.takeIf { it.isNotBlank() }
                    val errorDetails = buildString {
                        append("Download failed for $url: HTTP ${response.code} ${response.message}")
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
            targetFile.absolutePath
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
}
