package com.forgeandfable.ui.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryInboxCredentialsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun savingAndClearingTorBoxKeyUpdatesInboxWithoutTogglingProvider() {
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Inbox").performClick()
        compose.onNodeWithText("No debrid provider connected").assertIsDisplayed()
        compose.onNodeWithText("Open Sources").performClick()
        val torBoxKey = compose.onAllNodes(hasSetTextAction())[0]
        torBoxKey.performTextReplacement("invalid-test-key")
        compose.onAllNodes(hasText("Save & test"))[0].performClick()

        compose.onNodeWithText("Library").performClick()
        awaitText("Debrid Inbox")
        compose.onNodeWithText("No debrid provider connected").assertDoesNotExist()

        compose.onNodeWithText("Sources").performClick()
        torBoxKey.performTextReplacement("")
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasText("Save & test")).fetchSemanticsNodes().size == 2
        }
        compose.onAllNodes(hasText("Save & test"))[0].performClick()
        awaitText("Enter a TorBox API key first")
        compose.onNodeWithText("Library").performClick()
        awaitText("No debrid provider connected")
        compose.onNodeWithText("Open Sources").assertIsDisplayed()
        compose.onNodeWithText("Debrid Inbox").assertDoesNotExist()
    }

    private fun awaitText(text: String) {
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(text).assertIsDisplayed()
    }
}
