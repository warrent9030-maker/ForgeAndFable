package com.forgeandfable.ui.components

import com.forgeandfable.ui.screens.reader.ReaderPageTurns
import com.forgeandfable.ui.screens.reader.ReaderScrollTurn
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.ActionMode
import android.view.Menu
import android.view.MotionEvent
import android.view.MenuItem
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI
import java.security.SecureRandom
import kotlin.math.roundToInt

/** What the reader asked to do with a text selection. */
enum class EpubSelectionAction { HIGHLIGHT, NOTE }

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "ClickableViewAccessibility")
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
    highlightsJson: String = "[]",
    scrollTarget: EpubScrollTarget? = null,
    onSelectionAction: (EpubSelectionAction, EpubSelection) -> Unit = { _, _ -> },
    onHighlightTapped: (Long) -> Unit = {},
    /**
     * A plain tap on the page (no highlight, link or selection under it), with
     * where it landed across the page: 0 at the left edge, 1 at the right.
     */
    onPageTapped: (xFraction: Double) -> Unit = {},
    /** The sentence being read aloud ([epubSpeakingJson]), kept marked and on screen; null for none. */
    speakingJson: String? = null,
    pageHandle: EpubPageHandle? = null,
) {
    val currentOnSelectionAction by rememberUpdatedState(onSelectionAction)
    val currentOnHighlightTapped by rememberUpdatedState(onHighlightTapped)
    val currentOnPageTapped by rememberUpdatedState(onPageTapped)
    // The path handler is immutable, so recreate the WebView when switching books.
    key(resourceDirectory) {
        // One nonce per WebView: it is part of the document, so a fresh one on
        // every recomposition would reload the page each time.
        val nonce = remember { newScriptNonce() }
        AndroidView(
            modifier = modifier,
            factory = viewFactory@{ context ->
                // The reader reports unusable books before this point; an empty
                // view is the last line of defence, never a thrown exception.
                val resourceRoot = epubResourceRoot(resourceDirectory, context.filesDir)
                    ?: return@viewFactory ReaderWebView(context)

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

                ReaderWebView(context).apply {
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
                            val state = view.tag as? EpubDocumentState ?: return
                            state.loaded = true
                            val requestedFraction = state.initialScrollFraction.coerceIn(0.0, 1.0)
                            view.post {
                                view.renderHighlights(state.highlightsJson)
                                val target = state.scrollTarget
                                if (target != null) {
                                    view.scrollToTarget(target, fallbackFraction = requestedFraction)
                                } else {
                                    view.scrollToFraction(requestedFraction)
                                }
                                state.speakingJson?.let(view::showSpeaking)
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
                    // Script runs only for the reader's own nonce'd page script; the
                    // page CSP blocks anything the book markup might carry.
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.domStorageEnabled = false
                    settings.blockNetworkLoads = true
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    addJavascriptInterface(
                        ReaderBridge(
                            onTapped = { id -> post { currentOnHighlightTapped(id) } },
                            onPage = { x -> post { currentOnPageTapped(x) } },
                        ),
                        EPUB_BRIDGE_NAME,
                    )
                    onSelectionMenuItem = { action, finish ->
                        // Read the selection before closing the toolbar: closing it
                        // clears the selection.
                        evaluateJavascript("window.forgeReader && forgeReader.capture()") { result ->
                            finish()
                            evaluateJavascript("window.forgeReader && forgeReader.clearSelection()", null)
                            parseEpubSelection(result)?.let { currentOnSelectionAction(action, it) }
                        }
                    }
                    // Lets an opening scroll stop following the page once the reader touches it.
                    setOnTouchListener { view, event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                            (view.tag as? EpubDocumentState)?.touched = true
                        }
                        false
                    }
                    setOnScrollChangeListener { view, _, scrollY, _, _ ->
                        val webView = view as WebView
                        val scrollable = webView.scrollableContentHeight().coerceAtLeast(1)
                        onScrollFractionChanged(scrollY.toDouble() / scrollable)
                    }
                    pageHandle?.webView = this
                }
            },
            update = { webView ->
                val sanitized = sanitizeEpubHtml(html)
                val document = """
                    <!doctype html>
                    <html>
                      <head>
                        <meta http-equiv="Content-Security-Policy" content="${epubContentSecurityPolicy(nonce)}">
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <style>$css</style>
                        <script nonce="$nonce">$EPUB_READER_SCRIPT</script>
                      </head>
                      <body>$sanitized</body>
                    </html>
                """.trimIndent()
                val documentKey = document.hashCode()
                val state = webView.tag as? EpubDocumentState
                when {
                    state == null || state.documentKey != documentKey -> {
                        webView.tag = EpubDocumentState(
                            documentKey = documentKey,
                            initialScrollFraction = initialScrollFraction,
                            scrollRequestId = scrollRequestId,
                            scrollTarget = scrollTarget,
                            highlightsJson = highlightsJson,
                            speakingJson = speakingJson,
                        )
                        webView.loadDataWithBaseURL(
                            epubChapterBase(chapterHref),
                            document,
                            "text/html",
                            "UTF-8",
                            null,
                        )
                    }
                    else -> {
                        if (state.highlightsJson != highlightsJson) {
                            state.highlightsJson = highlightsJson
                            if (state.loaded) webView.renderHighlights(highlightsJson)
                        }
                        if (state.speakingJson != speakingJson) {
                            state.speakingJson = speakingJson
                            if (state.loaded) webView.showSpeaking(speakingJson)
                        }
                        if (state.scrollRequestId != scrollRequestId) {
                            state.scrollRequestId = scrollRequestId
                            state.initialScrollFraction = initialScrollFraction
                            state.scrollTarget = scrollTarget
                            if (state.loaded) {
                                webView.post {
                                    if (scrollTarget != null) {
                                        webView.scrollToTarget(scrollTarget, initialScrollFraction)
                                    } else {
                                        webView.scrollToFraction(initialScrollFraction)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            onRelease = { webView ->
                pageHandle?.let { if (it.webView === webView) it.webView = null }
                webView.stopLoading()
                webView.removeJavascriptInterface(EPUB_BRIDGE_NAME)
                webView.destroy()
            },
        )
    }
}

/**
 * Adds Highlight and Add note to the floating text-selection toolbar, ahead of
 * the system's own Copy / Share / Select all.
 */
private class ReaderWebView(context: Context) : WebView(context) {
    /** Called with the chosen action and a callback that closes the selection toolbar. */
    var onSelectionMenuItem: (EpubSelectionAction, finish: () -> Unit) -> Unit = { _, finish -> finish() }

    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionMode(SelectionCallback(callback), type)

    private inner class SelectionCallback(
        private val wrapped: ActionMode.Callback,
    ) : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            // Added first so, at equal order, they lead the system's items.
            menu.add(Menu.NONE, MENU_HIGHLIGHT, 0, "Highlight")
            menu.add(Menu.NONE, MENU_NOTE, 0, "Add note")
            return wrapped.onCreateActionMode(mode, menu)
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean =
            wrapped.onPrepareActionMode(mode, menu)

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            val action = when (item.itemId) {
                MENU_HIGHLIGHT -> EpubSelectionAction.HIGHLIGHT
                MENU_NOTE -> EpubSelectionAction.NOTE
                else -> return wrapped.onActionItemClicked(mode, item)
            }
            onSelectionMenuItem(action) { mode.finish() }
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) = wrapped.onDestroyActionMode(mode)

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
            if (wrapped is ActionMode.Callback2) {
                wrapped.onGetContentRect(mode, view, outRect)
            } else {
                super.onGetContentRect(mode, view, outRect)
            }
        }
    }

    private companion object {
        const val MENU_HIGHLIGHT = 0x4646_0001
        const val MENU_NOTE = 0x4646_0002
    }
}

/** Lets the reader screen ask the page a question; holds the WebView only while it is shown. */
class EpubPageHandle {
    internal var webView: WebView? = null

    /**
     * Scrolls one screen forward or back ([ReaderPageTurns.scrollTurn]), or
     * calls [onChapterEdge] when the chapter's end or start is already showing.
     */
    fun turn(forward: Boolean, onChapterEdge: () -> Unit) {
        val view = webView ?: return
        (view.tag as? EpubDocumentState)?.touched = true
        when (val turn = ReaderPageTurns.scrollTurn(view.scrollY, view.scrollableContentHeight(), view.height, forward)) {
            is ReaderScrollTurn.ScrollTo -> view.scrollTo(0, turn.y)
            ReaderScrollTurn.ChapterEdge -> onChapterEdge()
        }
    }

    /** The body-text offset at the top of the screen, or null when the page cannot tell. */
    fun firstVisibleTextOffset(callback: (Int?) -> Unit) {
        val view = webView ?: return callback(null)
        view.evaluateJavascript("window.forgeReader ? forgeReader.firstVisibleOffset() : null") { result ->
            callback(result?.toIntOrNull())
        }
    }
}

/** The only object the page script can reach. It accepts a highlight id and nothing else. */
private class ReaderBridge(
    private val onTapped: (Long) -> Unit,
    private val onPage: (Double) -> Unit,
) {
    @JavascriptInterface
    fun onHighlightTapped(id: String?) {
        id?.toLongOrNull()?.let(onTapped)
    }

    /** A tap on the page that hit no highlight or link, and how far across the page it landed. */
    @JavascriptInterface
    fun onPageTapped(xFraction: String?) = onPage(xFraction?.toDoubleOrNull()?.coerceIn(0.0, 1.0) ?: Double.NaN)
}

private const val SCROLL_SETTLE_MIN_ATTEMPTS = 3
private const val SCROLL_SETTLE_MAX_ATTEMPTS = 15
private const val SCROLL_SETTLE_DELAY_MS = 100L
private const val EPUB_PATH = "/epub/"
private const val ASSET_PATH = "/assets/"
private const val EPUB_ORIGIN = "https://appassets.androidplatform.net$EPUB_PATH"

private class EpubDocumentState(
    val documentKey: Int,
    var initialScrollFraction: Double,
    var scrollRequestId: Long,
    var scrollTarget: EpubScrollTarget?,
    var highlightsJson: String,
    var speakingJson: String?,
    var loaded: Boolean = false,
    /** The reader has touched or turned this page since it loaded. */
    var touched: Boolean = false,
)

private fun newScriptNonce(): String {
    val bytes = ByteArray(16).also(SecureRandom()::nextBytes)
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun WebView.showSpeaking(json: String?) {
    evaluateJavascript("window.forgeReader && forgeReader.showSpeaking(${json ?: "null"})", null)
}

private fun WebView.renderHighlights(json: String) {
    evaluateJavascript("window.forgeReader && forgeReader.render($json)", null)
}

private fun WebView.scrollToTarget(target: EpubScrollTarget, fallbackFraction: Double) {
    evaluateJavascript("window.forgeReader && forgeReader.scrollTo(${target.toJson()})") { found ->
        if (found != "true") scrollToFraction(fallbackFraction)
    }
}

private fun WebView.scrollableContentHeight(): Int =
    (contentHeight * resources.displayMetrics.density - height).roundToInt().coerceAtLeast(0)

/**
 * Scrolls to [fraction] of the chapter and keeps following it while the page
 * settles. When a chapter reports loaded, its height can still be the
 * previous chapter's, or not laid out yet, so a single scroll landed short:
 * "back from a chapter's start" stopped well before the previous chapter's
 * end, and reopening near a chapter's end could open at its top. Following
 * stops once the position holds, or as soon as the reader touches or turns
 * the page.
 */
private fun WebView.scrollToFraction(fraction: Double, attempt: Int = 0, lastY: Int = -1) {
    if (attempt > 0 && (tag as? EpubDocumentState)?.touched == true) return
    val y = (scrollableContentHeight() * fraction.coerceIn(0.0, 1.0)).roundToInt()
    scrollTo(0, y)
    if (fraction <= 0.0) return
    val settled = attempt >= SCROLL_SETTLE_MIN_ATTEMPTS && y == lastY
    if (!settled && attempt < SCROLL_SETTLE_MAX_ATTEMPTS) {
        postDelayed({ scrollToFraction(fraction, attempt + 1, y) }, SCROLL_SETTLE_DELAY_MS)
    }
}

/**
 * The directory a book's resources were unpacked into, or null when it is
 * missing or sits outside app storage — in which case the reader reports an
 * error instead of letting the WebView reach outside `filesDir`.
 */
internal fun epubResourceRoot(directory: String, filesDir: File): File? {
    val root = runCatching { File(directory).canonicalFile }.getOrNull() ?: return null
    val files = runCatching { filesDir.canonicalFile }.getOrNull() ?: return null
    return root.takeIf { it.isDirectory && it.toPath().startsWith(files.toPath()) }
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
