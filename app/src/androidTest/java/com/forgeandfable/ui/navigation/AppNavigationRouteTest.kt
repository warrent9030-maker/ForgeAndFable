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
                composable(Routes.SOURCES) { Text("Sources") }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun homeToBookDetail_buildsTypedItemRoute() {
        assertEquals(Routes.HOME, navController.currentDestination?.route)

        navController.navigate(Routes.bookDetailRoute(41L))
        composeRule.waitForIdle()

        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
        assertEquals(41L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))
    }

    @Test
    fun bookDetailCanNavigateToReaderAndBack() {
        navController.navigate(Routes.bookDetailRoute(7L))
        navController.navigate(Routes.readerRoute(7L))
        composeRule.waitForIdle()

        assertEquals(Routes.READER, navController.currentDestination?.route)
        assertEquals(7L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))

        navController.popBackStack()
        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
    }

    @Test
    fun searchHistoryRouteReturnsToBookDetail() {
        navController.navigate(Routes.SEARCH)
        assertEquals(Routes.SEARCH, navController.currentDestination?.route)

        navController.navigate(Routes.bookDetailRoute(99L))
        composeRule.waitForIdle()

        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
        assertEquals(99L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))
    }
}
