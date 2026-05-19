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
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val targetFile = createTargetFile(fileNameHint)
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "ForgeAndFable/1.0")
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
                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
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
