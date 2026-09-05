package com.forgeandfable.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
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
            val controller = remember {
                TestNavHostController(composeRule.activity).apply {
                    navigatorProvider.addNavigator(ComposeNavigator())
                }
            }
            navController = controller
            NavHost(navController = controller, startDestination = Routes.HOME) {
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
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun homeToBookDetail_buildsTypedItemRoute() {
        assertEquals(Routes.HOME, navController.currentDestination?.route)

        composeRule.runOnIdle { navController.navigate(Routes.bookDetailRoute(41L)) }

        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
        assertEquals(41L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))
    }

    @Test
    fun bookDetailCanNavigateToReaderAndBack() {
        composeRule.runOnIdle {
            navController.navigate(Routes.bookDetailRoute(7L))
            navController.navigate(Routes.readerRoute(7L))
        }

        assertEquals(Routes.READER, navController.currentDestination?.route)
        assertEquals(7L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))

        composeRule.runOnIdle { navController.popBackStack() }
        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
    }

    @Test
    fun peopleBrowseOpensEncodedNarratorRoute() {
        composeRule.runOnIdle {
            navController.navigate(Routes.PEOPLE)
            navController.navigate(Routes.personDetailRoute("narrator", "Renée / Reader"))
        }

        assertEquals(Routes.PERSON_DETAIL, navController.currentDestination?.route)
        assertEquals("narrator", navController.currentBackStackEntry?.arguments?.getString("kind"))
        assertEquals("Renée / Reader", navController.currentBackStackEntry?.arguments?.getString("name"))
    }

    @Test
    fun searchHistoryRouteReturnsToBookDetail() {
        composeRule.runOnIdle { navController.navigate(Routes.SEARCH) }
        assertEquals(Routes.SEARCH, navController.currentDestination?.route)

        composeRule.runOnIdle { navController.navigate(Routes.bookDetailRoute(99L)) }

        assertEquals(Routes.BOOK_DETAIL, navController.currentDestination?.route)
        assertEquals(99L, navController.currentBackStackEntry?.arguments?.getLong("itemId"))
    }
}
