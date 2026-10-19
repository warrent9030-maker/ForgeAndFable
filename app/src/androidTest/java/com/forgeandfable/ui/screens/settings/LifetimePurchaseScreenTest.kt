package com.forgeandfable.ui.screens.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.forgeandfable.data.billing.BillingStatus
import com.forgeandfable.data.billing.BillingUiState
import com.forgeandfable.domain.billing.EntitlementState
import com.forgeandfable.domain.billing.TrialStatus
import com.forgeandfable.ui.theme.ForgeAndFableTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Every state runs at normal and 2× font scale; a device TalkBack pass remains a release gate. */
@RunWith(Parameterized::class)
class LifetimePurchaseScreenTest(private val fontScale: Float) {
    companion object {
        private const val PRICE = "£8.99"
        private const val DAY_MILLIS = 24 * 60 * 60 * 1_000L

        @JvmStatic
        @Parameterized.Parameters(name = "fontScale={0}")
        fun fontScales() = listOf(arrayOf(1f), arrayOf(2f))
    }

    @get:Rule val compose = createComposeRule()
    private var starts = 0
    private var buys = 0
    private var restores = 0
    private var retries = 0
    private var exits = 0
    private var displayedAccess by mutableStateOf(EntitlementState(loading = false))
    private var displayedStore by mutableStateOf(BillingUiState(BillingStatus.READY, PRICE))

    private fun show(
        access: EntitlementState = EntitlementState(loading = false),
        store: BillingUiState = BillingUiState(BillingStatus.READY, PRICE),
        starting: Boolean = false,
        trialMessage: String? = null,
        canLaunchPurchase: Boolean = true,
    ) {
        displayedAccess = access
        displayedStore = store
        compose.setContent {
            val deviceDensity = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(deviceDensity, fontScale)) {
                ForgeAndFableTheme {
                    LifetimePurchaseContent(
                        access = displayedAccess,
                        store = displayedStore,
                        starting = starting,
                        trialMessage = trialMessage,
                        canLaunchPurchase = canLaunchPurchase,
                        onStartTrial = { starts++ },
                        onBuy = { buys++ },
                        onRestore = { restores++ },
                        onRetry = { retries++ },
                        onNavigateBack = { exits++ },
                    )
                }
            }
        }
    }

    private fun action(label: String, substring: Boolean = false) =
        compose.onNode(hasText(label, substring = substring) and hasClickAction())

    private fun trialAction() = action("Start free trial", substring = true)

    private fun SemanticsNodeInteraction.assertReachable(): SemanticsNodeInteraction {
        performScrollTo().assertIsDisplayed()
        val actionNode = fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        var hasLayout = false
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getResults ->
            hasLayout = getResults(results)
        }
        assertTrue("Action must expose its text layout", hasLayout)
        assertTrue("Action must have a readable label", results.isNotEmpty())

        results.forEach { result ->
            val label = result.layoutInput.text.text
            val labelNode = compose.onNode(
                hasText(label) and hasAnyAncestor(hasClickAction()),
                useUnmergedTree = true,
            ).assertIsDisplayed().fetchSemanticsNode()
            // SemanticsNode.size is the actual measured size, without ancestor clipping.
            // boundsInRoot includes ancestor clipping and therefore detects viewport truncation.
            val actualSize = labelNode.size
            val visibleBounds = labelNode.boundsInRoot
            val diagnostic = buildString {
                append("label=").append(label)
                append("; fontScale=").append(fontScale)
                append("; inputConstraints=").append(result.layoutInput.constraints)
                append("; layoutSize=").append(result.size)
                append("; paragraphSize=(").append(result.multiParagraph.width)
                    .append(", ").append(result.multiParagraph.height).append(')')
                append("; actualLabelSize=").append(actualSize)
                append("; labelVisibleBounds=").append(visibleBounds)
                append("; actionSize=").append(actionNode.size)
                append("; actionVisibleBounds=").append(actionNode.boundsInRoot)
                append("; didOverflowWidth=").append(result.didOverflowWidth)
                append("; didOverflowHeight=").append(result.didOverflowHeight)
                append("; didExceedMaxLines=").append(result.multiParagraph.didExceedMaxLines)
                append("; maxLines=").append(result.layoutInput.maxLines)
                append("; softWrap=").append(result.layoutInput.softWrap)
                append("; overflow=").append(result.layoutInput.overflow)
                append("; textAlign=").append(result.layoutInput.style.textAlign)
                append("; lineCount=").append(result.lineCount)
                for (line in 0 until result.lineCount) {
                    append("; line[").append(line).append("]={start=")
                        .append(result.getLineStart(line))
                    append(", end=").append(result.getLineEnd(line, visibleEnd = false))
                    append(", left=").append(result.getLineLeft(line))
                    append(", right=").append(result.getLineRight(line))
                    append(", advanceWidth=").append(
                        kotlin.math.abs(result.getLineRight(line) - result.getLineLeft(line)),
                    )
                    append(", top=").append(result.getLineTop(line))
                    append(", bottom=").append(result.getLineBottom(line))
                    append(", ellipsized=").append(result.isLineEllipsized(line)).append('}')
                }
            }

            // Float text metrics and integer measured bounds can differ by a pixel.
            val tolerancePx = 1f
            assertTrue("Label must have positive measured bounds: $diagnostic",
                actualSize.width > 0 && actualSize.height > 0)
            assertTrue("Label must be fully visible after scrolling: $diagnostic",
                visibleBounds.width + tolerancePx >= actualSize.width &&
                    visibleBounds.height + tolerancePx >= actualSize.height)
            assertTrue("Action must be fully visible after scrolling: $diagnostic",
                actionNode.boundsInRoot.width + tolerancePx >= actionNode.size.width &&
                    actionNode.boundsInRoot.height + tolerancePx >= actionNode.size.height)
            assertTrue("Label must contain at least one laid-out line: $diagnostic", result.lineCount > 0)
            assertFalse("Label must not lose lines: $diagnostic", result.multiParagraph.didExceedMaxLines)
            assertTrue("Label height must fit its measured node: $diagnostic",
                result.multiParagraph.height <= actualSize.height + tolerancePx)

            for (line in 0 until result.lineCount) {
                assertFalse("Label must not be ellipsized: $diagnostic", result.isLineEllipsized(line))
                // Compose 1.9.1's simple-String semantics recreates a paragraph at the
                // original maximum width while retaining the smaller real layoutSize.
                // Its centered line origin can therefore be offset from the real node.
                // Glyph advance width is alignment-independent; comparing it to the
                // actual node width catches real horizontal truncation without treating
                // unused synthetic paragraph width as clipped text.
                val advanceWidth = kotlin.math.abs(result.getLineRight(line) - result.getLineLeft(line))
                assertTrue("Label line must fit its measured width: $diagnostic",
                    advanceWidth <= actualSize.width + tolerancePx)
                assertTrue("Label line must fit its measured height: $diagnostic",
                    result.getLineTop(line) >= -tolerancePx &&
                        result.getLineBottom(line) <= actualSize.height + tolerancePx)
            }
            assertEquals("Label must include every character: $diagnostic",
                label.length, result.getLineEnd(result.lineCount - 1, visibleEnd = false))
        }
        return this
    }

    private fun SemanticsNodeInteraction.clickReachable() =
        assertReachable().assertIsEnabled().performClick()

    private fun SemanticsNodeInteraction.tapDisabled() =
        assertReachable().assertIsNotEnabled().performTouchInput { click() }

    private fun assertPoliteAnnouncement(text: String) {
        compose.onNodeWithText(text).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
        )
    }

    private fun assertCallbacks(
        starts: Int = 0,
        buys: Int = 0,
        restores: Int = 0,
        retries: Int = 0,
        exits: Int = 0,
    ) {
        compose.runOnIdle {
            assertEquals(starts, this.starts)
            assertEquals(buys, this.buys)
            assertEquals(restores, this.restores)
            assertEquals(retries, this.retries)
            assertEquals(exits, this.exits)
        }
    }

    @Test fun openingScreenDoesNotStartTrialOrLaunchPurchase() {
        show()
        compose.onNodeWithText("Forge & Fable").assertExists()
        compose.onNodeWithText("Read. Listen.\nMake it yours.").assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading),
        )
        compose.onNodeWithText("30-day free trial").assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading),
        )
        compose.onNodeWithText("Your trial begins when you tap below and lasts exactly 30 days.").assertExists()
        compose.onNodeWithText("No automatic charge when your trial ends.").assertExists()
        assertPoliteAnnouncement("30-day free trial not started")
        assertCallbacks()
        trialAction().clickReachable()
        assertCallbacks(starts = 1)
    }

    @Test fun readyPurchaseUsesExactLocalizedPriceAndOnlyLaunchesOnTap() {
        val localizedPrice = "1.299,00 €"
        show(store = BillingUiState(BillingStatus.READY, localizedPrice))
        assertCallbacks()
        action("Buy lifetime • $localizedPrice").clickReachable()
        assertCallbacks(buys = 1)
    }

    @Test fun startingTrialDisablesRepeatedStartAndRestore() {
        show(starting = true)
        trialAction().assertDoesNotExist()
        action("Starting…").tapDisabled()
        action("Restore purchases").tapDisabled()
        action("Back to my library").clickReachable()
        assertCallbacks(exits = 1)
    }

    @Test fun trialFeedbackIsAnnouncedWithoutLaunchingAnything() {
        val message = "Your 30-day trial has started. You won't be charged automatically."
        show(
            access = EntitlementState(
                loading = false, trialStatus = TrialStatus.ACTIVE,
                trialExpiryUtcMillis = 30 * DAY_MILLIS,
            ),
            trialMessage = message,
        )
        assertPoliteAnnouncement(message)
        trialAction().assertDoesNotExist()
        assertCallbacks()
    }

    @Test fun activeTrialShowsRemainingDaysAndKeepsLifetimePurchaseAvailable() {
        show(access = EntitlementState(
            loading = false, trialStatus = TrialStatus.ACTIVE,
            trialExpiryUtcMillis = 21 * DAY_MILLIS,
        ))
        assertPoliteAnnouncement("21 days left in your free trial")
        trialAction().assertDoesNotExist()
        action("Buy lifetime • $PRICE").clickReachable()
        assertCallbacks(buys = 1)
    }

    @Test fun lastTrialDayUsesSingularStatus() {
        show(access = EntitlementState(
            loading = false, trialStatus = TrialStatus.ACTIVE,
            trialExpiryUtcMillis = DAY_MILLIS,
        ))
        assertPoliteAnnouncement("1 day left in your free trial")
        trialAction().assertDoesNotExist()
        assertCallbacks()
    }

    @Test fun expiredTrialKeepsPurchaseRestoreAndExitReachable() {
        show(access = EntitlementState(loading = false, trialStatus = TrialStatus.EXPIRED))
        assertPoliteAnnouncement("Free trial ended • library and exports preserved")
        trialAction().assertDoesNotExist()
        action("Buy lifetime • $PRICE").clickReachable()
        action("Restore purchases").clickReachable()
        action("Back to my library").clickReachable()
        assertCallbacks(buys = 1, restores = 1, exits = 1)
    }

    @Test fun ownedLifetimeDoesNotOfferTrialOrDuplicatePurchaseWhenStoreIsOffline() {
        show(
            access = EntitlementState(loading = false, lifetimeOwned = true),
            store = BillingUiState(BillingStatus.UNAVAILABLE, PRICE),
        )
        assertPoliteAnnouncement("Lifetime access • available offline")
        trialAction().assertDoesNotExist()
        action("Buy lifetime", substring = true).assertDoesNotExist()
        action("Purchase unavailable").assertDoesNotExist()
        action("Restore purchases").clickReachable()
        action("Retry access recovery").clickReachable()
        action("Back to my library").clickReachable()
        assertCallbacks(restores = 1, retries = 1, exits = 1)
    }

    @Test fun loadingDoesNotFlashTrialOrBuyAction() {
        show(access = EntitlementState())
        assertPoliteAnnouncement("Loading access…")
        trialAction().assertDoesNotExist()
        action("Buy lifetime", substring = true).assertDoesNotExist()
        action("Purchase unavailable").assertDoesNotExist()
        action("Restore purchases").clickReachable()
        action("Back to my library").clickReachable()
        assertCallbacks(restores = 1, exits = 1)
    }

    @Test fun unavailableTrialPreservesRecoveryRestoreAndExit() {
        show(
            access = EntitlementState(
                loading = false, trialStatus = TrialStatus.UNAVAILABLE, storeProblem = true,
            ),
            store = BillingUiState(BillingStatus.UNAVAILABLE),
        )
        assertPoliteAnnouncement("Access needs recovery • library preserved")
        trialAction().assertDoesNotExist()
        action("Purchase unavailable").tapDisabled()
        action("Retry access recovery").clickReachable()
        action("Restore purchases").clickReachable()
        action("Back to my library").clickReachable()
        assertCallbacks(restores = 1, retries = 1, exits = 1)
    }

    @Test fun storeProblemDoesNotOfferANewTrial() {
        show(access = EntitlementState(loading = false, storeProblem = true))
        assertPoliteAnnouncement("Access needs recovery • library preserved")
        trialAction().assertDoesNotExist()
        action("Retry access recovery").clickReachable()
        assertCallbacks(retries = 1)
    }

    @Test fun pendingPurchaseCannotLaunchAgainAndRestoreRemainsAvailable() {
        val message = "Payment is pending in Google Play."
        show(store = BillingUiState(BillingStatus.PENDING, PRICE, message))
        assertPoliteAnnouncement(message)
        action("Purchase in progress").tapDisabled()
        action("Restore purchases").clickReachable()
        action("Back to my library").clickReachable()
        assertCallbacks(restores = 1, exits = 1)
    }

    @Test fun purchasingCannotLaunchAgainAndCheckStatusRemainsAvailable() {
        val message = "Connecting to Google Play…"
        show(store = BillingUiState(BillingStatus.PURCHASING, PRICE, message))
        assertPoliteAnnouncement(message)
        action("Purchase in progress").tapDisabled()
        action("Check purchase status").clickReachable()
        action("Back to my library").clickReachable()
        assertCallbacks(restores = 1, exits = 1)
    }

    @Test fun cancelledPurchaseCanBeRetriedExplicitly() {
        val message = "Purchase cancelled. Your existing access is unchanged."
        show(store = BillingUiState(BillingStatus.CANCELLED, PRICE, message))
        assertPoliteAnnouncement(message)
        assertCallbacks()
        action("Buy lifetime • $PRICE").clickReachable()
        assertCallbacks(buys = 1)
    }

    @Test fun purchaseTransitionsDoNotAutomaticallyRelaunchOrKeepStaleButtons() {
        show()
        action("Buy lifetime • $PRICE").clickReachable()
        for (status in listOf(BillingStatus.PURCHASING, BillingStatus.PENDING)) {
            compose.runOnIdle { displayedStore = BillingUiState(status, PRICE) }
            action("Purchase in progress").tapDisabled()
            assertCallbacks(buys = 1)
        }
        compose.runOnIdle { displayedStore = BillingUiState(BillingStatus.CANCELLED, PRICE) }
        assertCallbacks(buys = 1)
        action("Buy lifetime • $PRICE").clickReachable()
        compose.runOnIdle {
            displayedStore = BillingUiState(BillingStatus.PURCHASED, PRICE)
            displayedAccess = EntitlementState(loading = false, lifetimeOwned = true)
        }
        assertPoliteAnnouncement("Lifetime access • available offline")
        action("Buy lifetime", substring = true).assertDoesNotExist()
        action("Purchase in progress").assertDoesNotExist()
        trialAction().assertDoesNotExist()
        assertCallbacks(buys = 2)
    }

    @Test fun trialTransitionsRemoveStartActionAndKeepLibraryExit() {
        show()
        trialAction().clickReachable()
        compose.runOnIdle {
            displayedAccess = EntitlementState(
                loading = false, trialStatus = TrialStatus.ACTIVE,
                trialExpiryUtcMillis = 30 * DAY_MILLIS,
            )
        }
        assertPoliteAnnouncement("30 days left in your free trial")
        trialAction().assertDoesNotExist()
        compose.runOnIdle { displayedAccess = displayedAccess.copy(trialStatus = TrialStatus.EXPIRED) }
        assertPoliteAnnouncement("Free trial ended • library and exports preserved")
        trialAction().assertDoesNotExist()
        action("Back to my library").clickReachable()
        assertCallbacks(starts = 1, exits = 1)
    }

    @Test fun missingLocalizedPriceDisablesPurchaseRatherThanGuessing() {
        show(store = BillingUiState(BillingStatus.UNAVAILABLE))
        compose.onNodeWithText("Price unavailable from Google Play").assertExists()
        action("Purchase unavailable").tapDisabled()
        action("Buy lifetime", substring = true).assertDoesNotExist()
        trialAction().clickReachable()
        action("Retry access recovery").clickReachable()
        assertCallbacks(starts = 1, retries = 1)
    }

    @Test fun readyWithoutPriceCannotLaunchPurchase() {
        show(store = BillingUiState(BillingStatus.READY))
        action("Purchase unavailable").tapDisabled()
        assertCallbacks()
    }

    @Test fun billingErrorCannotLaunchWithStalePriceAndOffersRecovery() {
        val message = "Google Play couldn't complete the purchase. Try Restore before buying again."
        show(store = BillingUiState(BillingStatus.ERROR, PRICE, message))
        assertPoliteAnnouncement(message)
        action("Buy lifetime • $PRICE").tapDisabled()
        action("Retry access recovery").clickReachable()
        action("Restore purchases").clickReachable()
        assertCallbacks(restores = 1, retries = 1)
    }

    @Test fun unavailableStoreCannotLaunchWithStalePrice() {
        show(store = BillingUiState(BillingStatus.UNAVAILABLE, PRICE))
        action("Buy lifetime • $PRICE").tapDisabled()
        action("Retry access recovery").clickReachable()
        assertCallbacks(retries = 1)
    }

    @Test fun loadingStoreCannotLaunchWithStalePrice() {
        show(store = BillingUiState(BillingStatus.LOADING, PRICE))
        action("Buy lifetime • $PRICE").tapDisabled()
        assertCallbacks()
    }

    @Test fun purchasedStoreCannotRelaunchWhileOwnershipRefreshes() {
        show(store = BillingUiState(BillingStatus.PURCHASED, PRICE))
        action("Buy lifetime • $PRICE").tapDisabled()
        assertCallbacks()
    }

    @Test fun missingActivityDisablesPurchaseButKeepsRestoreAvailable() {
        show(canLaunchPurchase = false)
        action("Buy lifetime • $PRICE").tapDisabled()
        action("Restore purchases").clickReachable()
        assertCallbacks(restores = 1)
    }

    @Test fun pendingAcknowledgementKeepsOwnedAccessAndRecoveryNotice() {
        show(access = EntitlementState(
            loading = false, lifetimeOwned = true, pendingAcknowledgementCount = 1,
        ))
        assertPoliteAnnouncement("Lifetime access • available offline")
        compose.onNodeWithText(
            "Purchase confirmation is still pending. Connect and retry soon so Google Play can finish processing it.",
        ).assertExists()
        assertPoliteAnnouncement(
            "Purchase confirmation is still pending. Connect and retry soon so Google Play can finish processing it.",
        )
        action("Buy lifetime", substring = true).assertDoesNotExist()
        action("Restore purchases").clickReachable()
        assertCallbacks(restores = 1)
    }

    @Test fun toolbarBackInvokesOnlyNavigation() {
        show()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed().performClick()
        assertCallbacks(exits = 1)
    }
}
