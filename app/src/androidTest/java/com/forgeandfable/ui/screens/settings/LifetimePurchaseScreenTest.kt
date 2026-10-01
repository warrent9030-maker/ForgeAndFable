package com.forgeandfable.ui.screens.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import com.forgeandfable.data.billing.BillingStatus
import com.forgeandfable.data.billing.BillingUiState
import com.forgeandfable.domain.billing.EntitlementState
import com.forgeandfable.domain.billing.TrialStatus
import com.forgeandfable.ui.theme.ForgeAndFableTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Semantics/large-font coverage; a physical-device TalkBack pass remains a release gate. */
class LifetimePurchaseScreenTest {
    @get:Rule val compose = createComposeRule()
    private var starts = 0
    private var buys = 0
    private var restores = 0
    private var exits = 0

    private fun show(
        access: EntitlementState = EntitlementState(loading = false),
        store: BillingUiState = BillingUiState(BillingStatus.READY, "£8.99"),
        fontScale: Float = 1f,
    ) {
        compose.setContent {
            val deviceDensity = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(deviceDensity, fontScale)) {
                ForgeAndFableTheme {
                    LifetimePurchaseContent(
                        access = access, store = store,
                        onStartTrial = { starts++ }, onBuy = { buys++ }, onRestore = { restores++ },
                        onRetry = {}, onNavigateBack = { exits++ },
                    )
                }
            }
        }
    }

    @Test fun openingScreenDoesNotStartTrialOrLaunchPurchase() {
        show()
        compose.waitForIdle()
        assertEquals(0, starts)
        assertEquals(0, buys)
        compose.onNodeWithText("Start free trial • 30 days").performScrollTo().performClick()
        assertEquals(1, starts)
    }

    @Test fun pendingPurchaseCannotLaunchAgainAndRestoreRemainsAvailable() {
        show(store = BillingUiState(BillingStatus.PENDING, "£8.99", "Payment is pending in Google Play."))
        compose.onNodeWithText("Purchase in progress").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Restore purchases").performScrollTo().performClick()
        assertEquals(0, buys)
        assertEquals(1, restores)
    }

    @Test fun missingLocalizedPriceDisablesPurchaseRatherThanGuessing() {
        show(store = BillingUiState(BillingStatus.UNAVAILABLE))
        compose.onNodeWithText("Price unavailable from Google Play").assertExists()
        compose.onNodeWithText("Purchase unavailable").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Buy lifetime • £8.99").assertDoesNotExist()
    }

    @Test fun expiredTrialAtLargeFontKeepsRestoreAndExitReachable() {
        show(access = EntitlementState(loading = false, trialStatus = TrialStatus.EXPIRED), fontScale = 2f)
        compose.onNodeWithText("Free trial ended • library and exports preserved").assertExists()
        compose.onNodeWithText("Start free trial • 30 days").assertDoesNotExist()
        compose.onNodeWithText("Restore purchases").performScrollTo().performClick()
        compose.onNodeWithText("Back to my library").performScrollTo().performClick()
        assertEquals(1, restores)
        assertEquals(1, exits)
    }

    @Test fun loadingDoesNotFlashTrialOrBuyAction() {
        show(access = EntitlementState())
        compose.onNodeWithText("Loading access…").assertExists()
        compose.onNodeWithText("Start free trial • 30 days").assertDoesNotExist()
        compose.onNodeWithText("Buy lifetime • £8.99").assertDoesNotExist()
    }
}
