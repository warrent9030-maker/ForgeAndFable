package com.forgeandfable.ui.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.MainActivity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProviderTestEntryPoint
import com.forgeandfable.ui.screens.settings.TorBoxKeyFieldTag
import com.forgeandfable.ui.screens.settings.TorBoxSaveButtonTag
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryInboxCredentialsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() = clearCredentials()

    @After
    fun tearDown() = clearCredentials()

    @Test
    fun savingAndClearingTorBoxKeyUpdatesInboxWithoutTogglingProvider() {
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Inbox").performClick()
        compose.onNodeWithText("No debrid provider connected").assertIsDisplayed()
        compose.onNodeWithText("Open Sources").performClick()
        val torBoxKey = compose.onNodeWithTag(TorBoxKeyFieldTag)
        val saveTorBoxKey = compose.onNodeWithTag(TorBoxSaveButtonTag)
        torBoxKey.performTextReplacement("invalid-test-key")
        saveTorBoxKey.performClick()

        compose.onNodeWithText("Library").performClick()
        awaitText("Debrid Inbox")
        compose.onNodeWithText("No debrid provider connected").assertDoesNotExist()

        compose.onNodeWithText("Sources").performClick()
        torBoxKey.performTextReplacement("")
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasTestTag(TorBoxSaveButtonTag) and isEnabled())
                .fetchSemanticsNodes().isNotEmpty()
        }
        saveTorBoxKey.performClick()
        awaitText("Enter a TorBox API key first")
        compose.onNodeWithText("Library").performClick()
        awaitText("No debrid provider connected")
        compose.onNodeWithText("Open Sources").assertIsDisplayed()
        compose.onNodeWithText("Debrid Inbox").assertDoesNotExist()
    }

    private fun clearCredentials() = runBlocking {
        val tokenProvider = EntryPointAccessors.fromApplication(
            ApplicationProvider.getApplicationContext(),
            TokenProviderTestEntryPoint::class.java,
        ).tokenProvider()
        DebridProviderKey.entries.forEach { tokenProvider.clearToken(it) }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(text).assertIsDisplayed()
    }
}
