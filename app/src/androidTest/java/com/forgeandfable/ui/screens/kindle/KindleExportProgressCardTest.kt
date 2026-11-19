package com.forgeandfable.ui.screens.kindle

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.domain.export.KindleExportStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KindleExportProgressCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun completedPreparationDirectsTheUserToSendFromTheirEmailApp() {
        showCard(KindleExportStatus.State.DONE)

        composeRule.onNodeWithText("Kindle email ready").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 1 ready to send").assertIsDisplayed()
        composeRule.onNodeWithText("Open the notification to send it in your email app.").assertIsDisplayed()
        composeRule.onNodeWithText("sent successfully", substring = true).assertDoesNotExist()
    }

    @Test
    fun ongoingPreparationDoesNotClaimThatSendingHasStarted() {
        showCard(KindleExportStatus.State.SENDING)

        composeRule.onNodeWithText("Preparing email").assertIsDisplayed()
        composeRule.onNodeWithText("Sending to Kindle", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("ready to send", substring = true).assertDoesNotExist()
    }

    private fun showCard(state: KindleExportStatus.State) {
        composeRule.setContent {
            KindleExportProgressCard(
                status = KindleExportStatus(
                    jobId = "test-export",
                    totalBooks = 1,
                    processedCount = 1,
                    state = state,
                ),
                onDismiss = {},
                onRetry = {},
                onOpenSettings = {},
            )
        }
    }
}
