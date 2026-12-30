package com.forgeandfable.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.NavOptions
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.navArgument
import com.forgeandfable.ui.screens.discover.DiscoverScreen
import com.forgeandfable.ui.screens.discover.DiscoverViewModel
import com.forgeandfable.ui.screens.home.HomeScreen
import com.forgeandfable.ui.screens.home.LibraryScreen
import com.forgeandfable.ui.screens.home.LibraryViewModel
import com.forgeandfable.ui.screens.opds.OpdsBrowseScreen
import com.forgeandfable.ui.screens.opds.OpdsBrowseViewModel
import com.forgeandfable.ui.screens.sources.SourcesScreen
import com.forgeandfable.ui.screens.sources.SourcesViewModel
import com.forgeandfable.ui.screens.settings.BackupSettingsScreen
import com.forgeandfable.ui.screens.settings.DownloadsSettingsScreen
import com.forgeandfable.ui.screens.settings.KindleSettingsScreen
import com.forgeandfable.ui.screens.settings.PlaybackSettingsScreen
import com.forgeandfable.ui.screens.settings.PrivacySettingsScreen
import com.forgeandfable.ui.screens.settings.ReadingGoalsSettingsScreen
import com.forgeandfable.ui.screens.settings.ReadingSettingsScreen
import com.forgeandfable.ui.screens.settings.SettingsSection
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
import com.forgeandfable.ui.screens.realdebrid.RealDebridQueueScreen
import com.forgeandfable.ui.screens.realdebrid.RealDebridQueueViewModel
import com.forgeandfable.ui.screens.torbox.TorBoxQueueScreen
import com.forgeandfable.ui.screens.torbox.TorBoxQueueViewModel
import com.forgeandfable.ui.screens.people.PersonDetailScreen
import com.forgeandfable.ui.screens.people.PersonDetailViewModel
import com.forgeandfable.ui.screens.people.PeopleBrowseScreen
import com.forgeandfable.ui.screens.people.PeopleBrowseViewModel
import android.net.Uri

object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val DISCOVER = "discover"
    const val SOURCES = "sources"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val SETTINGS_PLAYBACK = "settings/playback"
    const val SETTINGS_READING = "settings/reading"
    const val SETTINGS_GOALS = "settings/goals"
    const val SETTINGS_DOWNLOADS = "settings/downloads"
    const val SETTINGS_KINDLE = "settings/kindle"
    const val SETTINGS_BACKUP = "settings/backup"
    const val SETTINGS_PRIVACY = "settings/privacy"
    const val SEARCH = "search"
    const val DOWNLOADS = "downloads"
    const val PLAYER = "player"
    const val TORBOX_QUEUE = "torbox_queue"
    const val REALDEBRID_QUEUE = "realdebrid_queue"
    const val READER = "reader/{itemId}"
    const val BOOK_DETAIL = "bookdetail/{itemId}"
    const val PERSON_DETAIL = "person/{kind}/{name}"
    const val PEOPLE = "people"
    const val OPDS = "opds/{catalogueId}?url={url}"

    fun readerRoute(itemId: Long): String = "reader/$itemId"
    fun bookDetailRoute(itemId: Long): String = "bookdetail/$itemId"
    fun personDetailRoute(kind: String, name: String): String =
        "person/${Uri.encode(kind)}/${Uri.encode(name)}"

    /** A catalogue's page at [url], or its first page. */
    fun opdsRoute(catalogueId: String, url: String? = null): String =
        "opds/${Uri.encode(catalogueId)}" + url?.let { "?url=${Uri.encode(it)}" }.orEmpty()
}

/**
 * Navigate between bottom-nav tabs with state preservation.
 *
 * A tab already on the back stack (Home always is; Sources is when it was
 * opened from Settings or a book) is shown by going back to it. Navigating
 * to it would save the pages above it and then restore them straight away,
 * so Home kept reopening Sources (lens ux-2026-11-01-1).
 */
fun NavHostController.navigateToBottomTab(route: String) {
    if (runCatching { getBackStackEntry(route) }.isSuccess) {
        popBackStack(route, inclusive = false)
        return
    }
    val options = NavOptions.Builder()
        .setPopUpTo(graph.findStartDestination().id, inclusive = false, saveState = true)
        .setLaunchSingleTop(true)
        .setRestoreState(true)
        .build()
    navigate(route = route, navOptions = options)
}

/** The four bottom-bar destinations. */
private val bottomTabRoutes = setOf(Routes.HOME, Routes.LIBRARY, Routes.DISCOVER, Routes.SOURCES)

/** True when one bottom tab is replacing another, which must not crossfade. */
private fun isBottomTabSwitch(target: NavBackStackEntry, initial: NavBackStackEntry): Boolean =
    target.destination.route in bottomTabRoutes && initial.destination.route in bottomTabRoutes

@Composable
fun AppNavigation(
    navController: NavHostController,
) {
    val transitionMs = 220
    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        // Bottom tabs are siblings of one surface, not pushes into new content,
        // so they swap without a crossfade. Before this, a tab switch composed
        // and drew both destinations — the library grid included — for 220 ms.
        // Push navigation into a detail, player, reader or settings keeps the fade.
        enterTransition = {
            if (isBottomTabSwitch(targetState, initialState)) {
                EnterTransition.None
            } else {
                fadeIn(animationSpec = tween(transitionMs))
            }
        },
        exitTransition = {
            if (isBottomTabSwitch(targetState, initialState)) {
                ExitTransition.None
            } else {
                fadeOut(animationSpec = tween(transitionMs))
            }
        },
        popEnterTransition = {
            if (isBottomTabSwitch(targetState, initialState)) {
                EnterTransition.None
            } else {
                fadeIn(animationSpec = tween(transitionMs))
            }
        },
        popExitTransition = {
            if (isBottomTabSwitch(targetState, initialState)) {
                ExitTransition.None
            } else {
                fadeOut(animationSpec = tween(transitionMs))
            }
        },
    ) {
        composable(Routes.DOWNLOADS) {
            val viewModel: LibraryViewModel = hiltViewModel()
            com.forgeandfable.ui.screens.home.DownloadsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onItemClick = { navController.navigate(Routes.bookDetailRoute(it)) },
            )
        }
        // ── Home (activity overview) ────────────────────────────
        composable(Routes.HOME) {
            val libraryViewModel: LibraryViewModel = hiltViewModel()
            HomeScreen(
                viewModel = libraryViewModel,
                onNavigateToBookDetail = { itemId ->
                    navController.navigate(Routes.bookDetailRoute(itemId))
                },
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToSearch = { navController.navigate(Routes.SEARCH) },
                onNavigateToDiscover = { navController.navigateToBottomTab(Routes.DISCOVER) },
                onNavigateToLibrary = { navController.navigateToBottomTab(Routes.LIBRARY) },
                onNavigateToDownloads = { navController.navigate(Routes.DOWNLOADS) },
                onNavigateToReader = { itemId -> navController.navigate(Routes.readerRoute(itemId)) },
            )
        }

        // ── Library (browse / shelves / inbox) ──────────────────
        composable(Routes.LIBRARY) {
            val libraryViewModel: LibraryViewModel = hiltViewModel()
            LibraryScreen(
                viewModel = libraryViewModel,
                onNavigateToBookDetail = { itemId ->
                    navController.navigate(Routes.bookDetailRoute(itemId))
                },
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToDiscover = { navController.navigateToBottomTab(Routes.DISCOVER) },
                onNavigateToSources = { navController.navigateToBottomTab(Routes.SOURCES) },
                onNavigateToPeople = { navController.navigate(Routes.PEOPLE) },
            )
        }

        // ── Discover ────────────────────────────────────────────
        composable(Routes.DISCOVER) {
            val discoverViewModel: DiscoverViewModel = hiltViewModel()
            DiscoverScreen(
                viewModel = discoverViewModel,
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToSearch = { navController.navigate(Routes.SEARCH) },
                onNavigateToBookDetail = { itemId ->
                    navController.navigate(Routes.bookDetailRoute(itemId))
                },
            )
        }

        // ── Sources Management ───────────────────────────────────
        composable(Routes.SOURCES) {
            val sourcesViewModel: SourcesViewModel = hiltViewModel()
            SourcesScreen(
                viewModel = sourcesViewModel,
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToTorBoxQueue = { navController.navigate(Routes.TORBOX_QUEUE) },
                onNavigateToRealDebridQueue = { navController.navigate(Routes.REALDEBRID_QUEUE) },
                onOpenOpdsCatalogue = { navController.navigate(Routes.opdsRoute(it)) },
            )
        }

        composable(
            route = Routes.OPDS,
            arguments = listOf(
                navArgument("catalogueId") { type = NavType.StringType },
                navArgument("url") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val catalogueId = entry.arguments?.getString("catalogueId").orEmpty()
            val viewModel: OpdsBrowseViewModel = hiltViewModel()
            OpdsBrowseScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpenFeed = { url -> navController.navigate(Routes.opdsRoute(catalogueId, url)) },
                onOpenBook = { itemId, isAudiobook ->
                    navController.navigate(if (isAudiobook) Routes.bookDetailRoute(itemId) else Routes.readerRoute(itemId))
                },
            )
        }

        composable(Routes.TORBOX_QUEUE) {
            val torBoxQueueViewModel: TorBoxQueueViewModel = hiltViewModel()
            TorBoxQueueScreen(
                viewModel = torBoxQueueViewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.REALDEBRID_QUEUE) {
            val realDebridQueueViewModel: RealDebridQueueViewModel = hiltViewModel()
            RealDebridQueueScreen(
                viewModel = realDebridQueueViewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        // ── Stats ───────────────────────────────────────────────
        composable(Routes.STATS) {
            val statsViewModel: StatsViewModel = hiltViewModel()
            StatsScreen(
                viewModel = statsViewModel,
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                onNavigateToSearch = { navController.navigate(Routes.SEARCH) },
                onNavigateBack = { navController.popBackStack() },
            )
        }

        // ── Settings ────────────────────────────────────────────
        composable(Routes.SETTINGS) {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            SettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToStats = { navController.navigate(Routes.STATS) },
                onNavigateToSources = { navController.navigate(Routes.SOURCES) },
                onOpenSection = { section ->
                    navController.navigate(settingsSectionRoute(section))
                },
            )
        }

        // ── Settings sub-screens ────────────────────────────────
        composable(Routes.SETTINGS_PLAYBACK) {
            PlaybackSettingsScreen(
                viewModel = hiltViewModel(),
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS_READING) {
            ReadingSettingsScreen(
                viewModel = hiltViewModel(),
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS_GOALS) {
            ReadingGoalsSettingsScreen(
                viewModel = hiltViewModel(),
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS_DOWNLOADS) {
            DownloadsSettingsScreen(
                viewModel = hiltViewModel(),
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS_KINDLE) {
            KindleSettingsScreen(
                viewModel = hiltViewModel(),
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS_BACKUP) {
            BackupSettingsScreen(
                viewModel = hiltViewModel(),
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS_PRIVACY) {
            PrivacySettingsScreen(onNavigateBack = { navController.popBackStack() })
        }

        // ── Search ──────────────────────────────────────────────
        composable(Routes.SEARCH) {
            val searchViewModel: SearchViewModel = hiltViewModel()
            SearchScreen(
                viewModel = searchViewModel,
                onNavigateBack = { navController.popBackStack() },
                onItemClick = { itemId ->
                    navController.navigate(Routes.bookDetailRoute(itemId))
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
                    navController.navigate(Routes.readerRoute(id))
                },
                onNavigateToPlayer = { navController.navigate(Routes.PLAYER) },
                // Pushed, as Settings does, so Back returns to this book; switching
                // tabs dropped it and Back went Home (lens ux-2026-10-27-2).
                onNavigateToSources = { navController.navigate(Routes.SOURCES) },
                onNavigateToAuthor = { name -> navController.navigate(Routes.personDetailRoute("author", name)) },
                onNavigateToNarrator = { name -> navController.navigate(Routes.personDetailRoute("narrator", name)) },
                onNavigateToBook = { id -> navController.navigate(Routes.bookDetailRoute(id)) },
            )
        }

        composable(Routes.PEOPLE) {
            val viewModel: PeopleBrowseViewModel = hiltViewModel()
            PeopleBrowseScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onPersonClick = { kind, name -> navController.navigate(Routes.personDetailRoute(kind, name)) },
            )
        }

        composable(
            route = Routes.PERSON_DETAIL,
            arguments = listOf(
                navArgument("kind") { type = NavType.StringType },
                navArgument("name") { type = NavType.StringType },
            ),
        ) {
            val viewModel: PersonDetailViewModel = hiltViewModel()
            PersonDetailScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onItemClick = { navController.navigate(Routes.bookDetailRoute(it)) },
            )
        }

        composable(Routes.PLAYER) {
            val playerViewModel: PlayerViewModel = hiltViewModel()
            PlayerScreen(
                viewModel = playerViewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenBook = { navController.navigate(Routes.bookDetailRoute(it)) },
            )
        }
    }
}

/** Maps a settings hub row to its destination. */
private fun settingsSectionRoute(section: SettingsSection): String = when (section) {
    SettingsSection.PLAYBACK -> Routes.SETTINGS_PLAYBACK
    SettingsSection.READING -> Routes.SETTINGS_READING
    SettingsSection.GOALS -> Routes.SETTINGS_GOALS
    SettingsSection.DOWNLOADS -> Routes.SETTINGS_DOWNLOADS
    SettingsSection.KINDLE -> Routes.SETTINGS_KINDLE
    SettingsSection.BACKUP -> Routes.SETTINGS_BACKUP
    SettingsSection.PRIVACY -> Routes.SETTINGS_PRIVACY
}
