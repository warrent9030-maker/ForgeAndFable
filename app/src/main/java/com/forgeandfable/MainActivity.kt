package com.forgeandfable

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
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.player.ForgePlayerManager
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
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.forgeandfable.data.billing.PlayBillingGateway
import com.forgeandfable.data.billing.EntitlementRepository

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var playerManager: ForgePlayerManager
    @Inject lateinit var snackbarController: SnackbarController
    @Inject lateinit var billing: PlayBillingGateway
    @Inject lateinit var entitlements: EntitlementRepository

    private var notificationItemId by mutableStateOf<Long?>(null)

    override fun onResume() {
        super.onResume()
        billing.onForeground()
    }

    override fun onStop() {
        lifecycleScope.launch { entitlements.checkpoint() }
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationItemId = notificationTarget(intent)
    }

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* progress notifications are optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notificationItemId = notificationTarget(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                billing.refresh()
                while (true) {
                    entitlements.checkpoint()
                    delay(60_000)
                }
            }
        }
        requestNotificationPermissionIfNeeded()
        enableEdgeToEdge()

        setContent {
            ForgeAndFableTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Background,
                ) {
                    val navController = rememberNavController()
                    val accessDenied by playerManager.accessDenied.collectAsStateWithLifecycle()
                    LaunchedEffect(accessDenied) {
                        if (accessDenied) {
                            playerManager.clearAccessDenied()
                            navController.navigate(Routes.LIFETIME) { launchSingleTop = true }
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
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = backStackEntry?.destination?.route
                    val selectedDestination = currentRoute.toBottomNavDestination()
                    val showBottomNav = selectedDestination != null
                    val playerState by playerManager.playbackState.collectAsStateWithLifecycle()
                    val showMiniPlayer = showBottomNav &&
                        MiniPlayerVisibility.shouldShow(
                            isPlaying = playerState.playWhenReady,
                            durationMs = playerState.durationMs,
                            hasTitle = playerState.currentTitle.isNotBlank(),
                        )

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
                                    if (showMiniPlayer) {
                                        val playbackProgress = PlaybackUx.progressMetrics(playerState)
                                        val currentChapterLabel =
                                            PlaybackUx.displayCurrentChapterLabel(playerState)
                                        MiniPlayer(
                                            title = playerState.currentTitle.ifBlank { "Nothing playing" },
                                            subtitle = currentChapterLabel.ifBlank {
                                                playerState.currentAuthor
                                            },
                                            progressFraction = playbackProgress.chapterProgressFraction,
                                            trailingSubtitle = PlaybackUx.bookRemainingLabel(
                                                playbackProgress.bookRemainingMs,
                                            ),
                                            isPlaying = playerState.playWhenReady,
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
                                                .padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                                        )
                                    }

                                    ForgeBottomNavBar(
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
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            AppNavigation(
                                navController = navController,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun notificationTarget(intent: Intent): Long? =
        intent.getLongExtra(EXTRA_OPEN_ITEM, 0L).takeIf { it > 0L }
            ?: 0L.takeIf { intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false) }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
        const val EXTRA_OPEN_ITEM = "open_item_id"
        const val EXTRA_OPEN_TAB = "open_tab"
        const val OPEN_TAB_LIBRARY = "library"
    }
}

private fun String?.toBottomNavDestination(): BottomNavDestination? = when (this) {
    Routes.HOME -> BottomNavDestination.HOME
    Routes.LIBRARY -> BottomNavDestination.LIBRARY
    Routes.DISCOVER -> BottomNavDestination.DISCOVER
    Routes.SOURCES -> BottomNavDestination.SOURCES
    else -> null
}

