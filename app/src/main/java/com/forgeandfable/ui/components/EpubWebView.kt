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
import kotlin.math.roundToInt

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubWebView(
    html: String,
    css: String,
    resourceDirectory: String,
    chapterHref: String,
    initialScrollFraction: Double,
    scrollRequestId: Long,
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
                        ASSET_PATH,
                        WebViewAssetLoader.AssetsPathHandler(context),
                    )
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

                        override fun onPageFinished(view: WebView, url: String?) {
                            val requestedFraction = (view.tag as? EpubDocumentTag)
                                ?.initialScrollFraction
                                ?.coerceIn(0.0, 1.0)
                                ?: return
                            view.post {
                                view.scrollToFraction(requestedFraction)
                                // A chapter that fits on screen never scrolls, so it
                                // would never report being read to the end. Without
                                // this a book whose last chapter is a single short
                                // page could not be finished.
                                if (view.contentHeight > 0 && view.scrollableContentHeight() == 0) {
                                    onScrollFractionChanged(1.0)
                                }
                            }
                        }
                    }
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.domStorageEnabled = false
                    settings.blockNetworkLoads = true
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setOnScrollChangeListener { view, _, scrollY, _, _ ->
                        val webView = view as WebView
                        val scrollable = webView.scrollableContentHeight().coerceAtLeast(1)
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
                val documentTag = EpubDocumentTag(
                    documentKey = document.hashCode(),
                    initialScrollFraction = initialScrollFraction,
                    scrollRequestId = scrollRequestId,
                )
                val previousTag = webView.tag as? EpubDocumentTag
                when {
                    previousTag?.documentKey != documentTag.documentKey -> {
                        webView.tag = documentTag
                        webView.loadDataWithBaseURL(
                            epubChapterBase(chapterHref),
                            document,
                            "text/html",
                            "UTF-8",
                            null,
                        )
                    }
                    previousTag?.scrollRequestId != documentTag.scrollRequestId -> {
                        webView.tag = documentTag
                        webView.post { webView.scrollToFraction(initialScrollFraction) }
                    }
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
private const val ASSET_PATH = "/assets/"
private const val EPUB_ORIGIN = "https://appassets.androidplatform.net$EPUB_PATH"

private data class EpubDocumentTag(
    val documentKey: Int,
    val initialScrollFraction: Double,
    val scrollRequestId: Long,
)

private fun WebView.scrollableContentHeight(): Int =
    (contentHeight * resources.displayMetrics.density - height).roundToInt().coerceAtLeast(0)

private fun WebView.scrollToFraction(fraction: Double) {
    scrollTo(0, (scrollableContentHeight() * fraction.coerceIn(0.0, 1.0)).roundToInt())
}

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

internal fun sanitizeEpubHtml(html: String): String {
    val cleaned = html
        .replace(Regex("""(?is)<script\b[^>]*>.*?</script>"""), "")
        .replace(Regex("""(?is)<(?:audio|video)\b[^>]*>.*?</(?:audio|video)>"""), "")
        .replace(Regex("""(?is)<(?:link|base)\b[^>]*>"""), "")
        .replace(Regex("""(?i)\son\w+\s*=\s*(['"]).*?\1"""), "")
    val body = Regex("""(?is)<body\b[^>]*>(.*?)</body>""")
        .find(cleaned)
        ?.groupValues
        ?.get(1)
        ?: cleaned
    return body
        .replace(Regex("""(?is)<\?xml\b.*?\?>"""), "")
        .replace(Regex("""(?is)<!doctype\b.*?>"""), "")
        .replace(Regex("""(?is)<head\b[^>]*>.*?</head>"""), "")
        .replace(Regex("""(?is)</?html\b[^>]*>"""), "")
        .replace(Regex("""(?is)</?body\b[^>]*>"""), "")
}
