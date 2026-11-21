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
        composeRule.onNodeWithText("Open the “Kindle export ready” notification", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("sent successfully", substring = true).assertDoesNotExist()
    }

    @Test
    fun ongoingPreparationDoesNotClaimThatSendingHasStarted() {
        showCard(KindleExportStatus.State.SENDING)

        composeRule.onNodeWithText("Preparing email").assertIsDisplayed()
        composeRule.onNodeWithText("Sending to Kindle", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("ready to send", substring = true).assertDoesNotExist()
    }

    @Test
    fun partialPreparationShowsTheReadyAttachmentAndRetryAction() {
        val failures = listOf(KindleExportStatus.BookFailure(1L, "Missing book", "File missing on device"))
        showCard(KindleExportStatus.State.FAILED, total = 2, failures = failures)

        composeRule.onNodeWithText("Kindle email ready").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2 ready to send").assertIsDisplayed()
        composeRule.onNodeWithText("Missing book").assertIsDisplayed()
        composeRule.onNodeWithText("Retry failed (1)").assertIsDisplayed()
    }

    @Test
    fun noNotificationDoesNotShowEmailReady() {
        val failures = listOf(KindleExportStatus.BookFailure(1L, "Book", "Enable notifications"))
        showCard(KindleExportStatus.State.FAILED, failures = failures)

        composeRule.onNodeWithText("Export failed").assertIsDisplayed()
        composeRule.onNodeWithText("Kindle email ready").assertDoesNotExist()
    }

    private fun showCard(
        state: KindleExportStatus.State,
        total: Int = 1,
        failures: List<KindleExportStatus.BookFailure> = emptyList(),
    ) {
        composeRule.setContent {
            KindleExportProgressCard(
                status = KindleExportStatus(
                    jobId = "test-export",
                    totalBooks = total,
                    processedCount = total,
                    state = state,
                    failures = failures,
                ),
                onDismiss = {},
                onRetry = {},
                onOpenSettings = {},
            )
        }
    }
}
