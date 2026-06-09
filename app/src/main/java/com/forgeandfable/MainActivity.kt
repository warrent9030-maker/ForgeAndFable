package com.forgeandfable

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.ui.components.BottomNavDestination
import com.forgeandfable.ui.components.ForgeBottomNavBar
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.navigation.AppNavigation
import com.forgeandfable.ui.navigation.Routes
import com.forgeandfable.ui.navigation.navigateToBottomTab
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.ForgeAndFableTheme
import com.forgeandfable.domain.player.PlaybackProgressTracker
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var playbackProgressTracker: PlaybackProgressTracker
    @Inject lateinit var playerManager: ForgePlayerManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playbackProgressTracker.start()
        enableEdgeToEdge()

        setContent {
            ForgeAndFableTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Background,
                ) {
                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = backStackEntry?.destination?.route
                    val selectedDestination = currentRoute.toBottomNavDestination()
                    val showBottomNav = selectedDestination != null
                    val playerState by playerManager.playbackState.collectAsState()
                    val showMiniPlayer = showBottomNav &&
                        (playerState.isPlaying || playerState.durationMs > 0L)

                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            if (showBottomNav && selectedDestination != null) {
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
                                            isPlaying = playerState.isPlaying,
                                            coverUrl = playerState.coverUrl,
                                            onPlayPauseClick = playerManager::togglePlayPause,
                                            onReplay10Click = playerManager::seekToPreviousChapter,
                                            onForward10Click = playerManager::seekToNextChapter,
                                            onClick = { navController.navigate(Routes.PLAYER) },
                                            modifier = Modifier
                                                .padding(start = 20.dp, end = 20.dp, bottom = 2.dp),
                                        )
                                    }

                                    ForgeBottomNavBar(
                                        selected = selectedDestination,
                                        onSelect = { dest ->
                                            when (dest) {
                                                BottomNavDestination.LIBRARY ->
                                                    navController.navigateToBottomTab(Routes.HOME)
                                                BottomNavDestination.DISCOVER ->
                                                    navController.navigateToBottomTab(Routes.DISCOVER)
                                                BottomNavDestination.SOURCES ->
                                                    navController.navigateToBottomTab(Routes.SOURCES)
                                                BottomNavDestination.STATS ->
                                                    navController.navigateToBottomTab(Routes.STATS)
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

    companion object {
        const val EXTRA_OPEN_TAB = "open_tab"
        const val OPEN_TAB_LIBRARY = "library"
    }
}

private fun String?.toBottomNavDestination(): BottomNavDestination? = when (this) {
    Routes.HOME -> BottomNavDestination.LIBRARY
    Routes.DISCOVER -> BottomNavDestination.DISCOVER
    Routes.SOURCES -> BottomNavDestination.SOURCES
    Routes.STATS -> BottomNavDestination.STATS
    else -> null
}
