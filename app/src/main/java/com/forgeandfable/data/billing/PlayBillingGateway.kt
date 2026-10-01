package com.forgeandfable.data.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import com.forgeandfable.BuildConfig
import com.forgeandfable.data.connectivity.NetworkConnectivityObserver
import com.forgeandfable.domain.billing.OwnershipReconciliation
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/** UI state is deliberately separate from durable access; failures never erase access. */
enum class BillingStatus { LOADING, READY, UNAVAILABLE, PURCHASING, PENDING, CANCELLED, ERROR, PURCHASED }
data class BillingUiState(
    val status: BillingStatus = BillingStatus.LOADING,
    val localizedPrice: String? = null,
    val message: String? = null,
)

@Singleton
class PlayBillingGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val entitlements: EntitlementRepository,
    private val connectivity: NetworkConnectivityObserver,
) {
    companion object { const val LIFETIME_PRODUCT = "lifetime_unlock" }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, _ ->
        purchaseInFlight = false
        show(BillingStatus.ERROR, "Access processing was interrupted. Your library is intact. Retry Restore.")
    })
    private val operations = Mutex()
    private val _uiState = MutableStateFlow(BillingUiState())
    val uiState: StateFlow<BillingUiState> = _uiState.asStateFlow()
    private val verifier = PlayPurchaseVerifier(BuildConfig.PLAY_BILLING_PUBLIC_KEY, "com.forgeandfable", LIFETIME_PRODUCT)
    private var product: ProductDetails? = null
    private var offer: ProductDetails.OneTimePurchaseOfferDetails? = null
    private var pending = false
    private var purchaseInFlight = false
    private var started = false
    private var refreshJob: Job? = null
    private var connecting: CompletableDeferred<Boolean>? = null
    private val client = BillingClient.newBuilder(context)
        .setListener { result, purchases ->
            scope.launch {
                operations.withLock {
                    purchaseInFlight = false
                    when (result.responseCode) {
                        BillingClient.BillingResponseCode.OK -> {
                            processPurchases(purchases.orEmpty(), completeQuery = false)
                            retryAcknowledgementsLocked()
                        }
                        BillingClient.BillingResponseCode.USER_CANCELED -> show(BillingStatus.CANCELLED, "Purchase cancelled. Your existing access is unchanged.")
                        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> reconcileLocked()
                        else -> show(BillingStatus.ERROR, "Google Play couldn't complete the purchase. Check Play and try Restore before buying again.")
                    }
                }
            }
        }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    fun start() {
        if (started) return
        started = true
        scope.launch { entitlements.initialize() }
        scope.launch {
            connectivity.isOnline.collect { online -> if (online) refresh() }
        }
    }

    /** Called on foreground and reconnect. A restored screen never relaunches the Play sheet. */
    fun refresh() {
        start()
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch {
            operations.withLock {
                entitlements.initialize()
                entitlements.checkpoint()
                if (!configured()) return@withLock
                if (!connect()) { unavailable(); return@withLock }
                reconcileLocked()
                loadProductLocked()
                retryAcknowledgementsLocked()
            }
        }
    }

    fun restore() = refresh()
    fun retryAcknowledgement() = refresh()

    fun purchase(activity: Activity) {
        // Guard synchronously, before launching a coroutine, against repeated taps.
        if (purchaseInFlight || pending || entitlements.state.value.loading || entitlements.state.value.lifetimeOwned) return
        if (!configured() || activity.isFinishing || activity.isDestroyed) return
        purchaseInFlight = true
        show(BillingStatus.PURCHASING, "Connecting to Google Play…")
        scope.launch {
            operations.withLock {
                try {
                    if (!connect()) { unavailable(); return@withLock }
                    // Reconcile immediately before launch so restore/account changes cannot lead to a duplicate flow.
                    if (!reconcileLocked()) return@withLock
                    if (pending || entitlements.state.value.lifetimeOwned) return@withLock
                    val oldPrice = _uiState.value.localizedPrice
                    if (!loadProductLocked()) return@withLock
                    if (oldPrice != null && oldPrice != _uiState.value.localizedPrice) {
                        show(BillingStatus.READY, "The Play price changed. Review the updated price and tap Buy again.")
                        return@withLock
                    }
                    if (activity.isFinishing || activity.isDestroyed) return@withLock
                    val details = product ?: return@withLock
                    val selectedOffer = offer ?: return@withLock
                    val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
                        .setOfferToken(selectedOffer.offerToken).build()
                    show(BillingStatus.PURCHASING, "Complete or cancel your purchase in Google Play.")
                    val result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build())
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) return@launch
                    if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) reconcileLocked()
                    else show(BillingStatus.ERROR, "Google Play couldn't open the purchase. Try Restore or retry.")
                } finally {
                    // If the Play sheet launched successfully the return@launch above still runs finally;
                    // status keeps repeat launches blocked until callback/foreground reconciliation.
                    purchaseInFlight = _uiState.value.status == BillingStatus.PURCHASING
                }
            }
        }
    }

    /** Worker returns false while durable acknowledgements still need retry. */
    suspend fun processBackgroundAcknowledgements(): Boolean = withContext(Dispatchers.Main.immediate) {
        operations.withLock {
            entitlements.initialize()
            // The durable work may precede the grant if the process died between commits.
            // Query Play even with an empty local store before declaring recovery complete.
            if (!configured() || !connect()) return@withLock false
            if (!reconcileLocked(scheduleRecovery = false)) return@withLock false
            retryAcknowledgementsLocked(scheduleRecovery = false)
            entitlements.pendingAcknowledgements(ignoreBackoff = true).isEmpty()
        }
    }

    private fun configured(): Boolean {
        if (context.packageName != "com.forgeandfable" || !verifier.isConfigured) {
            product = null; offer = null
            _uiState.value = BillingUiState(BillingStatus.UNAVAILABLE, message = "Purchases aren't available in this build. Your library, backups and exports remain available.")
            return false
        }
        return true
    }

    private suspend fun connect(): Boolean {
        if (client.isReady) return true
        connecting?.let { return withTimeoutOrNull(15_000) { it.await() } == true }
        val result = CompletableDeferred<Boolean>()
        connecting = result
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                result.complete(billingResult.responseCode == BillingClient.BillingResponseCode.OK)
            }
            override fun onBillingServiceDisconnected() {
                product = null; offer = null
                _uiState.value = BillingUiState(BillingStatus.UNAVAILABLE, message = "Google Play disconnected. Cached access is unchanged; reconnect and Restore.")
            }
        })
        return try { withTimeoutOrNull(15_000) { result.await() } == true } finally { connecting = null }
    }

    private suspend fun reconcileLocked(scheduleRecovery: Boolean = true): Boolean {
        val response = withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine<Pair<BillingResult, List<Purchase>>> { continuation ->
                client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { result, purchases ->
                    if (continuation.isActive) continuation.resume(result to purchases)
                }
            }
        }
        if (response == null || response.first.responseCode != BillingClient.BillingResponseCode.OK) {
            show(BillingStatus.ERROR, "Couldn't check ownership. Cached access is unchanged. Use the purchasing Google account and retry Restore.")
            return false
        }
        purchaseInFlight = false
        return processPurchases(response.second, completeQuery = true, scheduleRecovery = scheduleRecovery)
    }

    private suspend fun processPurchases(purchases: List<Purchase>, completeQuery: Boolean, scheduleRecovery: Boolean = true): Boolean {
        val matching = purchases.filter { LIFETIME_PRODUCT in it.products }
        val verified = mutableListOf<com.forgeandfable.domain.billing.VerifiedLifetimePurchase>()
        // Version 1 has one INAPP product. Unknown entries are not safe revocation evidence.
        var invalid = completeQuery && matching.size != purchases.size
        if (completeQuery || matching.isNotEmpty()) pending = false
        matching.forEach { purchase ->
            when (purchase.purchaseState) {
                Purchase.PurchaseState.PENDING -> pending = true
                Purchase.PurchaseState.PURCHASED -> {
                    val valid = verifier.verify(purchase.originalJson, purchase.signature)
                    if (valid == null) invalid = true else verified += valid
                }
                else -> invalid = true
            }
        }
        if (verified.isNotEmpty()) {
            // Persisted WorkManager work exists before granting, covering death between commit and ack.
            if (scheduleRecovery && verified.any { !it.acknowledged }) BillingAcknowledgementWorker.enqueue(context)
            verified.forEach { entitlements.recordVerifiedPurchase(it) }
        }
        if (completeQuery) {
            entitlements.reconcileOwnership(if (invalid) OwnershipReconciliation.Unreliable else OwnershipReconciliation.Complete(verified))
        }
        when {
            invalid -> show(BillingStatus.ERROR, "A Play purchase couldn't be verified. Existing access is unchanged; retry Restore.")
            entitlements.state.value.storeProblem -> show(BillingStatus.ERROR, "Purchase access couldn't be saved safely. Your library is intact. Retry Restore.")
            entitlements.state.value.lifetimeOwned -> show(BillingStatus.PURCHASED, "Lifetime access is available.")
            pending -> show(BillingStatus.PENDING, "Payment is pending in Google Play. Access starts only after payment completes; don't buy again.")
            completeQuery -> show(BillingStatus.READY, "No lifetime purchase found. If you purchased before, use the purchasing Google account and retry Restore.")
            else -> show(BillingStatus.READY)
        }
        return !invalid && !entitlements.state.value.storeProblem
    }

    private suspend fun loadProductLocked(): Boolean {
        product = null; offer = null
        val response = withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine<Pair<BillingResult, QueryProductDetailsResult>> { continuation ->
                val item = QueryProductDetailsParams.Product.newBuilder().setProductId(LIFETIME_PRODUCT).setProductType(BillingClient.ProductType.INAPP).build()
                client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(item)).build()) { result, details ->
                    if (continuation.isActive) continuation.resume(result to details)
                }
            }
        }
        val details = response?.second?.productDetailsList?.singleOrNull { it.productId == LIFETIME_PRODUCT }
        // Only an ordinary permanent purchase option, never a rental or preorder.
        val options = details?.oneTimePurchaseOfferDetailsList.orEmpty().filter { it.rentalDetails == null && it.preorderDetails == null }
        val selected = options.singleOrNull()
        if (response?.first?.responseCode != BillingClient.BillingResponseCode.OK || details == null || selected == null || selected.offerToken.isBlank()) {
            _uiState.value = BillingUiState(BillingStatus.UNAVAILABLE, message = "The lifetime price isn't available from Google Play. Retry later; Restore still works.")
            return false
        }
        product = details; offer = selected
        _uiState.value = _uiState.value.copy(localizedPrice = selected.formattedPrice)
        return true
    }

    private suspend fun retryAcknowledgementsLocked(scheduleRecovery: Boolean = true) {
        entitlements.checkpoint()
        val now = entitlements.state.value.effectiveNowUtcMillis
        for (ack in entitlements.pendingAcknowledgements()) {
            if (ack.retryAfterUtcMillis > now) continue
            val result = withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine<BillingResult> { continuation ->
                    client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(ack.purchaseToken).build()) { result ->
                        if (continuation.isActive) continuation.resume(result)
                    }
                }
            }
            if (result?.responseCode == BillingClient.BillingResponseCode.OK) entitlements.markAcknowledged(ack.purchaseToken)
            else entitlements.recordAcknowledgementFailure(ack.purchaseToken)
        }
        if (entitlements.pendingAcknowledgements(ignoreBackoff = true).isNotEmpty()) {
            if (scheduleRecovery) BillingAcknowledgementWorker.enqueue(context)
            show(BillingStatus.ERROR, "Your access is saved, but purchase confirmation is incomplete. Connect and retry soon; Google may refund an unconfirmed purchase.")
        }
    }

    private fun unavailable() {
        product = null; offer = null; purchaseInFlight = false
        _uiState.value = BillingUiState(BillingStatus.UNAVAILABLE, message = "Google Play is unavailable. Cached access is unchanged. Connect and retry Restore.")
    }
    private fun show(status: BillingStatus, message: String? = null) {
        _uiState.value = _uiState.value.copy(status = status, message = message)
    }
}
