package com.forgeandfable.ui.components

import android.annotation.SuppressLint

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubWebView(
    html: String,
    css: String,
    resourceDirectory: String,
    chapterHref: String,
    onScrollFractionChanged: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The path handler is immutable, so recreate the WebView when switching books.
    key(resourceDirectory) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                val resourceRoot = File(resourceDirectory).canonicalFile
                require(resourceRoot.isDirectory) { "EPUB resource directory does not exist" }
                require(resourceRoot.toPath().startsWith(context.filesDir.canonicalFile.toPath())) {
                    "EPUB resource directory must be inside app storage"
                }

                val assetLoader = WebViewAssetLoader.Builder()
                    .addPathHandler(
                        EPUB_PATH,
                        WebViewAssetLoader.InternalStoragePathHandler(context, resourceRoot),
                    )
                    .build()

                WebView(context).apply {
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest,
                        ): WebResourceResponse {
                            return assetLoader.shouldInterceptRequest(request.url)
                                ?: blockedResourceResponse()
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ): Boolean = true
                    }
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.domStorageEnabled = false
                    settings.blockNetworkLoads = true
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setOnScrollChangeListener { view, _, scrollY, _, _ ->
                        val webView = view as WebView
                        val contentHeightPx = webView.contentHeight
                        val scrollable = (contentHeightPx - webView.height).coerceAtLeast(1)
                        onScrollFractionChanged(scrollY.toDouble() / scrollable)
                    }
                }
            },
            update = { webView ->
                val sanitized = sanitizeEpubHtml(html)
                val document = """
                    <!doctype html>
                    <html>
                      <head>
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <style>$css</style>
                      </head>
                      <body>$sanitized</body>
                    </html>
                """.trimIndent()
                val documentKey = document.hashCode()
                if (webView.tag != documentKey) {
                    webView.tag = documentKey
                    webView.loadDataWithBaseURL(
                        epubChapterBase(chapterHref),
                        document,
                        "text/html",
                        "UTF-8",
                        null,
                    )
                }
            },
            onRelease = { webView ->
                webView.stopLoading()
                webView.destroy()
            },
        )
    }
}

private const val EPUB_PATH = "/epub/"
private const val EPUB_ORIGIN = "https://appassets.androidplatform.net$EPUB_PATH"

internal fun epubChapterBase(chapterHref: String): String {
    val chapterDirectory = chapterHref.substringBeforeLast('/', missingDelimiterValue = "")
    val encodedDirectory = chapterDirectory
        .split('/')
        .filter { it.isNotBlank() }
        .joinToString("/") { segment ->
            URI(null, null, "/$segment", null).rawPath.removePrefix("/")
        }
    return if (encodedDirectory.isBlank()) EPUB_ORIGIN else "$EPUB_ORIGIN$encodedDirectory/"
}

private fun blockedResourceResponse(): WebResourceResponse =
    WebResourceResponse(
        "text/plain",
        "UTF-8",
        ByteArrayInputStream(ByteArray(0)),
    )

internal fun sanitizeEpubHtml(html: String): String =
    html
        .replace(Regex("""(?is)<script\b[^>]*>.*?</script>"""), "")
        .replace(Regex("""(?is)<(?:audio|video)\b[^>]*>.*?</(?:audio|video)>"""), "")
        .replace(Regex("""(?is)<link\b[^>]*rel=["']?stylesheet["']?[^>]*>"""), "")
        .replace(Regex("""(?i)\son\w+\s*=\s*(['"]).*?\1"""), "")
