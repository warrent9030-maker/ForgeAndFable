package com.forgeandfable

import android.view.KeyEvent
import com.forgeandfable.ui.screens.reader.ReaderVolumeKeys
import com.forgeandfable.domain.player.showsPauseButton
import com.forgeandfable.domain.player.statusMessage
import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import com.forgeandfable.ui.components.NavigationLayout
import com.forgeandfable.ui.components.ForgeNavigationRail
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.readaloud.ReadAloudController
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.ui.components.BottomNavDestination
import com.forgeandfable.ui.components.ForgeBottomNavBar
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.components.MiniPlayerVisibility
import com.forgeandfable.ui.navigation.AppNavigation
import com.forgeandfable.ui.navigation.Routes
import com.forgeandfable.ui.navigation.navigateToBottomTab
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.ForgeAndFableTheme
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import com.forgeandfable.data.localimport.SharedFileImporter
import com.forgeandfable.data.localimport.SharedFileIntent
import com.forgeandfable.data.localimport.SharedFileRequest
import com.forgeandfable.data.localimport.SharedImportState
import com.forgeandfable.data.localimport.SharedImportTarget
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.first

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var playerManager: ForgePlayerManager
    @Inject lateinit var readAloudController: ReadAloudController
    @Inject lateinit var snackbarController: SnackbarController
    @Inject lateinit var sharedFileImporter: SharedFileImporter
    @Inject lateinit var libraryRepository: LibraryRepository

    private var notificationItemId by mutableStateOf<Long?>(null)
    private var notificationOpensPlayer by mutableStateOf(false)
    private var widgetTarget by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationItemId = notificationTarget(intent)
        notificationOpensPlayer = intent.action == ACTION_OPEN_PLAYER
        widgetTarget = intent.getStringExtra(EXTRA_WIDGET_OPEN)
        handleSharedFiles(intent)
    }

    /**
     * Starts importing files sent by "Open with" or "Share". Each intent is
     * handled once: it is marked afterwards, so a rotation or a relaunch from
     * Recents does not import it again.
     */
    private fun handleSharedFiles(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_SHARE_HANDLED, false)) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val request = SharedFileIntent.parse(intent.action, intent.dataString, streamUris(intent))
        if (request != SharedFileRequest.None) intent.putExtra(EXTRA_SHARE_HANDLED, true)
        when (request) {
            is SharedFileRequest.Import -> sharedFileImporter.import(request)
            is SharedFileRequest.Rejected -> snackbarController.show(request.message)
            SharedFileRequest.None -> Unit
        }
    }

    private fun streamUris(intent: Intent): List<String> {
        val extras = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
            )
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        val clip = intent.clipData?.let { data -> (0 until data.itemCount).mapNotNull { data.getItemAt(it).uri } }.orEmpty()
        return (extras + clip).map(Uri::toString)
    }

    // An open reader set to turn pages with the volume keys takes them before
    // Android changes the volume. Neither Compose nor the reader's WebView
    // handles volume keys, so they reach the activity.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        ReaderVolumeKeys.dispatch(keyCode, event.action, event.repeatCount) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        ReaderVolumeKeys.dispatch(keyCode, event.action, event.repeatCount) || super.onKeyUp(keyCode, event)

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* progress notifications are optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notificationItemId = notificationTarget(intent)
        notificationOpensPlayer = intent.action == ACTION_OPEN_PLAYER
        widgetTarget = intent.getStringExtra(EXTRA_WIDGET_OPEN)
        handleSharedFiles(intent)
        // The app is dark-only, so the system bars always get light icons. Left
        // to follow the system theme, a light system theme drew dark icons on
        // the app's near-black background.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        setContent {
            ForgeAndFableTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Background,
                ) {
                    val navController = rememberNavController()
                    LaunchedEffect(notificationOpensPlayer) {
                        if (notificationOpensPlayer) {
                            navController.currentBackStackEntryFlow.first()
                            val speakingItemId = readAloudController.state.value.itemId
                            if (speakingItemId == null) {
                                navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                            } else {
                                val entry = navController.currentBackStackEntry
                                val alreadyShowingBook = entry?.destination?.route == Routes.READER &&
                                    entry.arguments?.getLong("itemId") == speakingItemId
                                if (!alreadyShowingBook) {
                                    navController.navigate(Routes.readerRoute(speakingItemId))
                                }
                            }
                            notificationOpensPlayer = false
                            intent.action = null
                        }
                    }
                    LaunchedEffect(notificationItemId) {
                        notificationItemId?.let { id ->
                            navController.navigate(if (id > 0L) Routes.bookDetailRoute(id) else Routes.DOWNLOADS) { launchSingleTop = true }
                            notificationItemId = null
                            intent.removeExtra(EXTRA_OPEN_ITEM)
                            intent.removeExtra(EXTRA_OPEN_DOWNLOADS)
                        }
                    }
                    // The home-screen widget opens the player, or the library when it has nothing to show.
                    LaunchedEffect(widgetTarget) {
                        when (widgetTarget) {
                            WIDGET_OPEN_PLAYER -> navController.navigate(Routes.PLAYER) { launchSingleTop = true }
                            WIDGET_OPEN_LIBRARY -> navController.navigateToBottomTab(Routes.LIBRARY)
                            else -> return@LaunchedEffect
                        }
                        widgetTarget = null
                        intent.removeExtra(EXTRA_WIDGET_OPEN)
                    }
                    val sharedImport by sharedFileImporter.state.collectAsStateWithLifecycle()
                    LaunchedEffect(sharedImport) {
                        val finished = sharedImport as? SharedImportState.Finished ?: return@LaunchedEffect
                        when (val target = finished.target) {
                            is SharedImportTarget.Reader -> navController.navigate(Routes.readerRoute(target.itemId))
                            is SharedImportTarget.BookDetail -> navController.navigate(Routes.bookDetailRoute(target.itemId))
                            SharedImportTarget.Library -> navController.navigateToBottomTab(Routes.LIBRARY)
                            null -> Unit
                        }
                        finished.message?.let(snackbarController::show)
                        sharedFileImporter.acknowledge()
                    }
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = backStackEntry?.destination?.route
                    val selectedDestination = currentRoute.toBottomNavDestination()
                    val showBottomNav = selectedDestination != null
                    val useRail = NavigationLayout.useRail(LocalConfiguration.current.screenWidthDp)
                    // `playbackState` ticks once a second while audio plays and
                    // carries a List, so it is unstable to Compose. Nothing at this
                    // scope may read it directly: a position tick would then
                    // recompose the Scaffold, AppNavigation and the current
                    // screen. Only this boolean is derived here, and the mini
                    // player reads the state inside its own bottom-bar scope.
                    val playback by playerManager.playbackState.collectAsStateWithLifecycle()
                    val playbackActive by remember { derivedStateOf { playback.showsPauseButton } }

                    // Notifications are asked for when they are first needed, not on launch.
                    val activeDownloads by libraryRepository.countActiveDownloads()
                        .collectAsStateWithLifecycle(initialValue = 0)
                    val workStarted = playbackActive || activeDownloads > 0
                    var explainNotifications by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(workStarted) {
                        if (!workStarted) return@LaunchedEffect
                        when (
                            notificationPrompt.onWorkStarted(
                                sdkInt = Build.VERSION.SDK_INT,
                                granted = notificationsGranted(),
                                declinedBefore = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS),
                            )
                        ) {
                            NotificationPermissionPrompt.Step.REQUEST -> requestNotifications()
                            NotificationPermissionPrompt.Step.EXPLAIN_FIRST -> explainNotifications = true
                            NotificationPermissionPrompt.Step.NONE -> Unit
                        }
                    }
                    if (explainNotifications) {
                        AlertDialog(
                            onDismissRequest = { explainNotifications = false },
                            title = { Text("Allow notifications?") },
                            text = {
                                Text(
                                    "Forge & Fable uses a notification for playback controls on the lock screen " +
                                        "and for download progress. Playback and downloads work without it.",
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { explainNotifications = false; requestNotifications() }) { Text("Allow") }
                            },
                            dismissButton = {
                                TextButton(onClick = { explainNotifications = false }) { Text("Not now") }
                            },
                        )
                    }

                    val snackbarHostState = remember { SnackbarHostState() }
                    LaunchedEffect(snackbarController) {
                        snackbarController.messages.collect { message ->
                            snackbarHostState.showSnackbar(message)
                        }
                    }

                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            selectedDestination?.let { destination ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    ForgeMiniPlayerBar(
                                        playerManager = playerManager,
                                        navController = navController,
                                        addNavigationBarPadding = useRail,
                                    )

                                    if (!useRail) ForgeBottomNavBar(
                                        selected = destination,
                                        onSelect = { dest ->
                                            when (dest) {
                                                BottomNavDestination.HOME ->
                                                    navController.navigateToBottomTab(Routes.HOME)
                                                BottomNavDestination.LIBRARY ->
                                                    navController.navigateToBottomTab(Routes.LIBRARY)
                                                BottomNavDestination.DISCOVER ->
                                                    navController.navigateToBottomTab(Routes.DISCOVER)
                                                BottomNavDestination.SOURCES ->
                                                    navController.navigateToBottomTab(Routes.SOURCES)
                                            }
                                        },
                                    )
                                }
                            }
                        },
                    ) { innerPadding ->
                        // Always a Row, so showing or hiding the rail never moves
                        // AppNavigation to a new slot and resets the NavHost.
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            if (useRail && selectedDestination != null) {
                                ForgeNavigationRail(
                                    selected = selectedDestination,
                                    onSelect = { dest -> navController.navigateToBottomTab(dest.route) },
                                )
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                AppNavigation(
                                    navController = navController,
                                )
                                (sharedImport as? SharedImportState.Importing)?.let { importing ->
                                    SharedImportProgress(importing)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun notificationTarget(intent: Intent): Long? =
        intent.getLongExtra(EXTRA_OPEN_ITEM, 0L).takeIf { it > 0L }
            ?: 0L.takeIf { intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false) }

    private fun notificationsGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        /** Process-wide, so a recreated activity doesn't ask again. */
        private val notificationPrompt = NotificationPermissionPrompt()

        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
        const val ACTION_OPEN_PLAYER = "com.forgeandfable.OPEN_PLAYER"
        const val EXTRA_OPEN_ITEM = "open_item_id"
        const val EXTRA_OPEN_TAB = "open_tab"
        const val OPEN_TAB_LIBRARY = "library"
        const val EXTRA_WIDGET_OPEN = "widget_open"
        const val WIDGET_OPEN_PLAYER = "player"
        const val WIDGET_OPEN_LIBRARY = "library"
        private const val EXTRA_SHARE_HANDLED = "com.forgeandfable.share_handled"
    }
}

/**
 * The mini player, which is the only surface that needs the per-second
 * [com.forgeandfable.domain.player.PlaybackState]. It collects that state here
 * rather than in [MainActivity]'s root scope so its position tick recomposes
 * this bar alone, leaving navigation and the current screen skippable.
 */
@androidx.compose.runtime.Composable
private fun ForgeMiniPlayerBar(
    playerManager: ForgePlayerManager,
    navController: androidx.navigation.NavHostController,
    addNavigationBarPadding: Boolean,
) {
    val playerState by playerManager.playbackState.collectAsStateWithLifecycle()
    if (!MiniPlayerVisibility.shouldShow(
            isPlaying = playerState.showsPauseButton,
            durationMs = playerState.durationMs,
            hasTitle = playerState.currentTitle.isNotBlank(),
        )
    ) {
        return
    }
    val playbackProgress = PlaybackUx.progressMetrics(playerState)
    val currentChapterLabel = PlaybackUx.displayCurrentChapterLabel(playerState)
    MiniPlayer(
        title = playerState.currentTitle.ifBlank { "Nothing playing" },
        subtitle = currentChapterLabel.ifBlank { playerState.currentAuthor },
        progressFraction = playbackProgress.chapterProgressFraction,
        trailingSubtitle = PlaybackUx.compactRemainingLabel(playbackProgress.bookRemainingMs),
        isPlaying = playerState.showsPauseButton,
        statusMessage = playerState.statusMessage,
        coverUrl = playerState.coverUrl,
        onPlayPauseClick = playerManager::togglePlayPause,
        rewindSeconds = playerState.rewindSeconds,
        forwardSeconds = playerState.forwardSeconds,
        onReplayClick = { playerManager.seekBy(-playerState.rewindSeconds * 1_000L) },
        onForwardClick = { playerManager.seekBy(playerState.forwardSeconds * 1_000L) },
        onCloseClick = playerManager::stop,
        onClick = { navController.navigate(Routes.PLAYER) },
        modifier = Modifier
            .then(if (addNavigationBarPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
    )
}

/** A blocking card while shared files are copied in; it clears itself when the import finishes. */
@androidx.compose.runtime.Composable
private fun SharedImportProgress(state: SharedImportState.Importing) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background.copy(alpha = 0.72f))
            .clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(SurfaceContainerHigh)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (state.fileCount == 1) "Importing book…" else "Importing ${state.fileCount} files…",
                style = MaterialTheme.typography.titleMedium,
                color = OnSurface,
            )
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { state.progress.coerceIn(0f, 1f) },
                modifier = Modifier.width(220.dp),
                color = Primary,
            )
        }
    }
}

private fun String?.toBottomNavDestination(): BottomNavDestination? = when (this) {
    Routes.HOME -> BottomNavDestination.HOME
    Routes.LIBRARY -> BottomNavDestination.LIBRARY
    Routes.DISCOVER -> BottomNavDestination.DISCOVER
    Routes.SOURCES -> BottomNavDestination.SOURCES
    else -> null
}
