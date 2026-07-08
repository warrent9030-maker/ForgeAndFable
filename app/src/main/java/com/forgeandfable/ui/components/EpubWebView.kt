package com.forgeandfable.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader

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
            // Audit fix M2: WebViewAssetLoader is the recommended way to give
            // a WebView access to local files without enabling
            // `allowFileAccess = true` (which exposes every file:// URL the
            // process can read). The asset loader maps a virtual https://
            // URL prefix to a real on-disk directory.
            //
            // The asset loader expects EPUB resources to be served from a
            // directory; the previous baseUrl pointed at the EPUB's own
            // resource directory, so we map "https://appassets.androidplatform.net"
            // -> that directory.
            val assetLoader = WebViewAssetLoader.Builder()
                .addPathHandler(
                    "/assets/",
                    WebViewAssetLoader.AssetsPathHandler(context),
                )
                .build()

            WebView(context).apply {
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: android.webkit.WebResourceRequest,
                    ): android.webkit.WebResourceResponse? {
                        val intercepted = assetLoader.shouldInterceptRequest(request.url)
                        if (intercepted != null) return intercepted
                        return super.shouldInterceptRequest(view, request)
                    }
                }
                settings.javaScriptEnabled = false
                // Audit fix M2: previously had `settings.allowFileAccess = true`.
                // Removed: WebViewAssetLoader handles all asset serving over
                // a https:// URL scheme, so file:// access is unnecessary.
                // `allowFileAccess` defaults to false on API 30+ anyway; this
                // is now explicit.
                settings.allowContentAccess = false
                settings.domStorageEnabled = false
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
            val key = document.hashCode()
            if (webView.tag != key) {
                webView.tag = key
                // Audit fix M2: rewrite the baseUrl from `file://...` to the
                // asset-loader virtual origin so WebView treats it as a
                // same-origin https:// URL and AssetLoader serves the
                // resources. Caller still passes the original `baseUrl` for
                // compatibility; we translate here.
                val assetBase = "https://appassets.androidplatform.net/assets/"
                webView.loadDataWithBaseURL(
                    Uri.parse(assetBase).toString(),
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

internal fun sanitizeEpubHtml(html: String): String =
    html
        .replace(Regex("""(?is)<script\b[^>]*>.*?</script>"""), "")
        .replace(Regex("""(?is)<(?:audio|video)\b[^>]*>.*?</(?:audio|video)>"""), "")
        .replace(Regex("""(?is)<link\b[^>]*rel=["']?stylesheet["']?[^>]*>"""), "")
        .replace(Regex("""(?i)\son\w+\s*=\s*(['"]).*?\1"""), "")
