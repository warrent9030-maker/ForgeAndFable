package com.forgeandfable.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavType
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppNavigationRouteTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: TestNavHostController

    @Before
    fun setUpNavigationGraph() {
        composeRule.setContent {
            navController = TestNavHostController(composeRule.activity)
            navController.navigatorProvider.addNavigator(ComposeNavigator())
            NavHost(navController = navController, startDestination = Routes.HOME) {
                composable(Routes.HOME) { Text("Home") }
                composable(Routes.SEARCH) { Text("Search") }
                composable(
                    route = Routes.BOOK_DETAIL,
                    arguments = listOf(navArgument("itemId") { type = NavType.LongType }),
                ) { Text("Book detail") }
                composable(
                    route = Routes.READER,
                    arguments = listOf(navArgument("itemId") { type = NavType.LongType }),
                ) { Text("Reader") }
                composable(
                    route = Routes.PERSON_DETAIL,
                    arguments = listOf(
                        navArgument("kind") { type = NavType.StringType },
                        navArgument("name") { type = NavType.StringType },
                    ),
                ) { Text("Person detail") }
                composable(Routes.PEOPLE) { Text("People") }
                composable(Routes.SOURCES) { Text("Sources") }
                composable(Routes.SETTINGS) { Text("Settings") }
                composable(Routes.LIBRARY) { Text("Library") }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun homeToBookDetail_buildsTypedItemRoute() {
        assertEquals(Routes.HOME, navController.currentDestination?.route)

        onUi { navController.navigate(Routes.bookDetailRoute(41L)) }
        composeRule.waitForIdle()

        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
        assertEquals(41L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))
    }

    @Test
    fun bookDetailCanNavigateToReaderAndBack() {
        onUi { navController.navigate(Routes.bookDetailRoute(7L)) }
        onUi { navController.navigate(Routes.readerRoute(7L)) }
        composeRule.waitForIdle()

        assertEquals(Routes.READER, navController.currentDestination?.route)
        assertEquals(7L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))

        onUi { navController.popBackStack() }
        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
    }

    @Test
    fun peopleBrowseOpensEncodedNarratorRoute() {
        onUi { navController.navigate(Routes.PEOPLE) }
        onUi { navController.navigate(Routes.personDetailRoute("narrator", "Renée / Reader")) }
        composeRule.waitForIdle()

        assertEquals(Routes.PERSON_DETAIL, navController.currentDestination?.route)
        assertEquals("narrator", navController.currentBackStackEntry?.arguments?.getString("kind"))
        assertEquals("Renée / Reader", navController.currentBackStackEntry?.arguments?.getString("name"))
    }

    @Test
    fun searchHistoryRouteReturnsToBookDetail() {
        onUi { navController.navigate(Routes.SEARCH) }
        assertEquals(Routes.SEARCH, navController.currentDestination?.route)

        onUi { navController.navigate(Routes.bookDetailRoute(99L)) }
        composeRule.waitForIdle()

        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
        assertEquals(99L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))
    }

    /** Lens ux-2026-10-27-2: "Set up a source" from a book, then Back, must land on that book. */
    @Test
    fun setUpSourceFromBookDetailReturnsToTheBook() {
        onUi { navController.navigate(Routes.bookDetailRoute(12L)) }
        onUi { navController.navigate(Routes.SOURCES) }
        composeRule.waitForIdle()
        assertEquals(Routes.SOURCES, navController.currentDestination?.route)

        onUi { navController.popBackStack() }
        composeRule.waitForIdle()

        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
        assertEquals(12L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))
    }

    @Test
    fun theSourcesTabStillSwitchesTabsFromHome() {
        onUi { navController.navigateToBottomTab(Routes.SOURCES) }
        composeRule.waitForIdle()
        assertEquals(Routes.SOURCES, navController.currentDestination?.route)

        onUi { navController.popBackStack() }
        composeRule.waitForIdle()

        assertEquals(Routes.HOME, navController.currentDestination?.route)
    }

    /**
     * NavController must be driven from the main thread. Called from the test
     * thread, an entry could be torn down before it was created and the process
     * crashed ("State must be at least 'CREATED'"), failing every test here.
     */
    private fun onUi(block: () -> Unit) {
        composeRule.runOnUiThread(block)
        composeRule.waitForIdle()
    }

    /** lens ux-2026-11-01-1: Sources opened from Settings (or a book) left the Home tab unreachable. */
    @Test
    fun homeTabReachesHomeAfterSourcesWasOpenedFromSettings() {
        onUi { navController.navigate(Routes.SETTINGS) }
        onUi { navController.navigate(Routes.SOURCES) }

        onUi { navController.navigateToBottomTab(Routes.HOME) }
        assertEquals(Routes.HOME, navController.currentDestination?.route)

        // Another tab and back again still lands on Home, not on the pages left behind.
        onUi { navController.navigateToBottomTab(Routes.LIBRARY) }
        assertEquals(Routes.LIBRARY, navController.currentDestination?.route)
        onUi { navController.navigateToBottomTab(Routes.HOME) }
        assertEquals(Routes.HOME, navController.currentDestination?.route)
    }

    @Test
    fun backFromSourcesReturnsToWhereItWasOpened() {
        onUi { navController.navigate(Routes.SETTINGS) }
        onUi { navController.navigate(Routes.SOURCES) }
        onUi { navController.popBackStack() }
        assertEquals(Routes.SETTINGS, navController.currentDestination?.route)

        onUi { navController.navigate(Routes.bookDetailRoute(3L)) }
        onUi { navController.navigate(Routes.SOURCES) }
        onUi { navController.popBackStack() }
        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
    }

    @Test
    fun switchingTabsStillKeepsEachTabsPages() {
        onUi { navController.navigateToBottomTab(Routes.LIBRARY) }
        onUi { navController.navigate(Routes.bookDetailRoute(5L)) }
        onUi { navController.navigateToBottomTab(Routes.SOURCES) }
        assertEquals(Routes.SOURCES, navController.currentDestination?.route)

        onUi { navController.navigateToBottomTab(Routes.LIBRARY) }
        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
        // Tapping the tab you're on goes to its top.
        onUi { navController.navigateToBottomTab(Routes.LIBRARY) }
        assertEquals(Routes.LIBRARY, navController.currentDestination?.route)
    }
}
