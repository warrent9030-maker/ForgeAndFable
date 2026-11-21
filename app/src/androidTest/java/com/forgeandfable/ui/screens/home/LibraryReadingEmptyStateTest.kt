package com.forgeandfable.ui.screens.home

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.MainActivity
import com.forgeandfable.di.DebugDatabaseEntryPoint
import dagger.hilt.android.EntryPointAccessors
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryReadingEmptyStateTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun readingWithZeroItemsShowsEmptyState() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = EntryPointAccessors.fromApplication(context, DebugDatabaseEntryPoint::class.java)
            .database()
        // Clear the debug library before checking the empty Reading tab.
        database.clearAllTables()

        val intent = Intent(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            composeRule.onNodeWithText("Library").performClick()
            composeRule.onNodeWithContentDescription("Reading, 0 items").performClick()
            composeRule.onNodeWithText("Nothing in progress yet").assertIsDisplayed()
            composeRule.onNodeWithText("Start reading or listening to a book to see it here.")
                .assertIsDisplayed()
            composeRule.onNodeWithText("Continue reading").assertDoesNotExist()
        }
    }
}
