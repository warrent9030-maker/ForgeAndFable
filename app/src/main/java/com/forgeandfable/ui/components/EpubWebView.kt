package com.forgeandfable.ui.components

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubWebView(
    html: String,
    css: String,
    baseUrl: String,
    onScrollFractionChanged: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                webViewClient = WebViewClient()
                settings.javaScriptEnabled = false
                settings.allowFileAccess = true
                settings.allowContentAccess = false
                settings.domStorageEnabled = false
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                setOnScrollChangeListener { view, _, scrollY, _, _ ->
                    val webView = view as WebView
                    val contentHeightPx = (webView.contentHeight * webView.scale).toInt()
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
            val key = document.hashCode()
            if (webView.tag != key) {
                webView.tag = key
                webView.loadDataWithBaseURL(baseUrl, document, "text/html", "UTF-8", null)
            }
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.destroy()
        },
    )
}

internal fun sanitizeEpubHtml(html: String): String =
    html
        .replace(Regex("""(?is)<script\b[^>]*>.*?</script>"""), "")
        .replace(Regex("""(?is)<(?:audio|video)\b[^>]*>.*?</(?:audio|video)>"""), "")
        .replace(Regex("""(?is)<link\b[^>]*rel=["']?stylesheet["']?[^>]*>"""), "")
        .replace(Regex("""(?i)\son\w+\s*=\s*(['"]).*?\1"""), "")
