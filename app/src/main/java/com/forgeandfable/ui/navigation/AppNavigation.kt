package com.forgeandfable.ui.navigation

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.forgeandfable.ui.screens.discover.DiscoverScreen
import com.forgeandfable.ui.screens.home.HomeScreen
import com.forgeandfable.ui.screens.home.HomeViewModel
import com.forgeandfable.ui.screens.settings.SettingsScreen
import com.forgeandfable.ui.screens.settings.SettingsViewModel
import com.forgeandfable.ui.screens.reader.ReaderScreen
import com.forgeandfable.ui.screens.reader.ReaderViewModel
import com.forgeandfable.ui.screens.search.SearchScreen
import com.forgeandfable.ui.screens.search.SearchViewModel

object Routes {
    const val HOME = "home"
    const val DISCOVER = "discover"
    const val SOURCES = "sources"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val READER = "reader/{itemId}"
}

@Composable
fun AppNavigation(
    navController: NavHostController,
    homeViewModel: HomeViewModel,
) {
    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                viewModel = homeViewModel,
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToDiscover = { navController.navigate(Routes.DISCOVER) },
                onNavigateToSources = { navController.navigate(Routes.SOURCES) },
                onNavigateToStats = { navController.navigate(Routes.STATS) },
            )
        }

        composable(Routes.DISCOVER) {
            DiscoverScreen(
                onNavigateToLibrary = { navController.navigate(Routes.HOME) },
                onNavigateToSources = { navController.navigate(Routes.SOURCES) },
                onNavigateToStats = { navController.navigate(Routes.STATS) },
                onNavigateToSearch = { navController.navigate(Routes.SEARCH) },
            )
        }

        composable(Routes.SOURCES) {
            // Placeholder — would be a SourcesScreen similar to Home
            HomeScreen(
                viewModel = homeViewModel,
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToDiscover = { navController.navigate(Routes.DISCOVER) },
                onNavigateToSources = { /* already here */ },
                onNavigateToStats = { navController.navigate(Routes.STATS) },
            )
        }

        composable(Routes.STATS) {
            // Placeholder
            com.forgeandfable.ui.screens.stats.StatsScreen(
                onNavigateToLibrary = { navController.navigate(Routes.HOME) },
                onNavigateToDiscover = { navController.navigate(Routes.DISCOVER) },
                onNavigateToSources = { navController.navigate(Routes.SOURCES) },
            )
        }

        composable(Routes.SETTINGS) {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            SettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.SEARCH) {
            val searchViewModel: SearchViewModel = hiltViewModel()
            SearchScreen(
                viewModel = searchViewModel,
                onNavigateBack = { navController.popBackStack() },
                onItemClick = { itemId ->
                    navController.navigate("reader/$itemId")
                },
            )
        }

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
    }
}
