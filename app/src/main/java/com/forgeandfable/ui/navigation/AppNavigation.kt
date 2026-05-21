package com.forgeandfable.ui.navigation

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.NavOptions
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.navArgument
import com.forgeandfable.ui.screens.discover.DiscoverScreen
import com.forgeandfable.ui.screens.discover.DiscoverViewModel
import com.forgeandfable.ui.screens.home.LibraryScreen
import com.forgeandfable.ui.screens.home.LibraryViewModel
import com.forgeandfable.ui.screens.sources.SourcesScreen
import com.forgeandfable.ui.screens.sources.SourcesViewModel
import com.forgeandfable.ui.screens.settings.SettingsScreen
import com.forgeandfable.ui.screens.settings.SettingsViewModel
import com.forgeandfable.ui.screens.reader.ReaderScreen
import com.forgeandfable.ui.screens.reader.ReaderViewModel
import com.forgeandfable.ui.screens.search.SearchScreen
import com.forgeandfable.ui.screens.search.SearchViewModel
import com.forgeandfable.ui.screens.stats.StatsScreen
import com.forgeandfable.ui.screens.stats.StatsViewModel
import com.forgeandfable.ui.screens.detail.BookDetailScreen
import com.forgeandfable.ui.screens.detail.BookDetailViewModel
import com.forgeandfable.ui.screens.player.PlayerScreen
import com.forgeandfable.ui.screens.player.PlayerViewModel
import com.forgeandfable.ui.screens.torbox.TorBoxQueueScreen
import com.forgeandfable.ui.screens.torbox.TorBoxQueueViewModel

object Routes {
    const val HOME = "home"
    const val DISCOVER = "discover"
    const val SOURCES = "sources"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val PLAYER = "player"
    const val TORBOX_QUEUE = "torbox_queue"
    const val READER = "reader/{itemId}"
    const val BOOK_DETAIL = "bookdetail/{itemId}"
}

/** Navigate between bottom-nav tabs with state preservation. */
private fun NavHostController.navigateToTab(route: String) {
    val options = NavOptions.Builder()
        .setPopUpTo(graph.findStartDestination().id, inclusive = false, saveState = true)
        .setLaunchSingleTop(true)
        .setRestoreState(true)
        .build()
    navigate(route = route, navOptions = options)
}

@Composable
fun AppNavigation(
    navController: NavHostController,
) {
    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
    ) {
        // ── Library (Home) ──────────────────────────────────────
        composable(Routes.HOME) {
            val libraryViewModel: LibraryViewModel = hiltViewModel()
            LibraryScreen(
                viewModel = libraryViewModel,
                onNavigateToBookDetail = { itemId ->
                    navController.navigate("bookdetail/$itemId")
                },
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToDiscover = { navController.navigateToTab(Routes.DISCOVER) },
                onNavigateToSources = { navController.navigateToTab(Routes.SOURCES) },
                onNavigateToStats = { navController.navigateToTab(Routes.STATS) },
                onNavigateToSearch = { navController.navigate(Routes.SEARCH) },
                onNavigateToPlayer = { navController.navigate(Routes.PLAYER) },
            )
        }

        // ── Discover ────────────────────────────────────────────
        composable(Routes.DISCOVER) {
            val discoverViewModel: DiscoverViewModel = hiltViewModel()
            DiscoverScreen(
                viewModel = discoverViewModel,
                onNavigateToLibrary = { navController.navigateToTab(Routes.HOME) },
                onNavigateToSources = { navController.navigateToTab(Routes.SOURCES) },
                onNavigateToStats = { navController.navigateToTab(Routes.STATS) },
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToSearch = { navController.navigate(Routes.SEARCH) },
                onNavigateToBookDetail = { itemId ->
                    navController.navigate("bookdetail/$itemId")
                },
            )
        }

        // ── Sources Management ───────────────────────────────────
        composable(Routes.SOURCES) {
            val sourcesViewModel: SourcesViewModel = hiltViewModel()
            SourcesScreen(
                viewModel = sourcesViewModel,
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToLibrary = { navController.navigateToTab(Routes.HOME) },
                onNavigateToDiscover = { navController.navigateToTab(Routes.DISCOVER) },
                onNavigateToStats = { navController.navigateToTab(Routes.STATS) },
                onNavigateToTorBoxQueue = { navController.navigate(Routes.TORBOX_QUEUE) },
            )
        }

        composable(Routes.TORBOX_QUEUE) {
            val torBoxQueueViewModel: TorBoxQueueViewModel = hiltViewModel()
            TorBoxQueueScreen(
                viewModel = torBoxQueueViewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        // ── Stats ───────────────────────────────────────────────
        composable(Routes.STATS) {
            val statsViewModel: StatsViewModel = hiltViewModel()
            StatsScreen(
                viewModel = statsViewModel,
                onNavigateToLibrary = { navController.navigateToTab(Routes.HOME) },
                onNavigateToDiscover = { navController.navigateToTab(Routes.DISCOVER) },
                onNavigateToSources = { navController.navigateToTab(Routes.SOURCES) },
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToSearch = { navController.navigate(Routes.SEARCH) },
                onNavigateToPlayer = { navController.navigate(Routes.PLAYER) },
            )
        }

        // ── Settings ────────────────────────────────────────────
        composable(Routes.SETTINGS) {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            SettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        // ── Search ──────────────────────────────────────────────
        composable(Routes.SEARCH) {
            val searchViewModel: SearchViewModel = hiltViewModel()
            SearchScreen(
                viewModel = searchViewModel,
                onNavigateBack = { navController.popBackStack() },
                onItemClick = { itemId ->
                    navController.navigate("bookdetail/$itemId")
                },
            )
        }

        // ── Reader ──────────────────────────────────────────────
        composable(
            route = Routes.READER,
            arguments = listOf(navArgument("itemId") { type = NavType.LongType }),
        ) {
            val readerViewModel: ReaderViewModel = hiltViewModel()
            ReaderScreen(
                viewModel = readerViewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        // ── Book Detail ─────────────────────────────────────────
        composable(
            route = Routes.BOOK_DETAIL,
            arguments = listOf(navArgument("itemId") { type = NavType.LongType }),
        ) { backStackEntry ->
            val detailViewModel: BookDetailViewModel = hiltViewModel()
            val itemId = backStackEntry.arguments?.getLong("itemId") ?: return@composable
            BookDetailScreen(
                viewModel = detailViewModel,
                itemId = itemId,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToReader = { id ->
                    navController.navigate("reader/$id")
                },
                onNavigateToPlayer = { navController.navigate(Routes.PLAYER) },
            )
        }

        composable(Routes.PLAYER) {
            val playerViewModel: PlayerViewModel = hiltViewModel()
            PlayerScreen(
                viewModel = playerViewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
    }
}
