package com.forgeandfable.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.billing.BillingUiState
import com.forgeandfable.data.billing.BillingStatus
import com.forgeandfable.data.billing.PlayBillingGateway
import com.forgeandfable.data.billing.EntitlementRepository
import com.forgeandfable.domain.billing.EntitlementState
import com.forgeandfable.domain.billing.TrialStartResult
import com.forgeandfable.domain.billing.TrialStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class LifetimePurchaseViewModel @Inject constructor(
    private val entitlements: EntitlementRepository,
    private val billing: PlayBillingGateway,
) : ViewModel() {
    val access = entitlements.state
    val store = billing.uiState
    private val _starting = MutableStateFlow(false)
    val starting = _starting.asStateFlow()
    private val _trialMessage = MutableStateFlow<String?>(null)
    val trialMessage = _trialMessage.asStateFlow()
    init { billing.refresh() }

    fun startTrial() {
        if (_starting.value) return
        _starting.value = true
        viewModelScope.launch {
            try {
                _trialMessage.value = when (entitlements.startTrial()) {
                    TrialStartResult.STARTED -> "Your 30-day trial has started. You won't be charged automatically."
                    TrialStartResult.ALREADY_STARTED -> "Your trial start date hasn't changed."
                    TrialStartResult.UNAVAILABLE -> "The trial couldn't be saved safely. Retry access recovery or Restore; your library is intact."
                }
            } finally { _starting.value = false }
        }
    }
    fun buy(activity: Activity) = billing.purchase(activity)
    fun restore() = billing.restore()
    fun retry() {
        viewModelScope.launch { entitlements.retryLoad(); billing.refresh() }
    }
}

internal fun lifetimeStatus(access: EntitlementState): String = when {
    access.loading -> "Loading access…"
    access.lifetimeOwned -> "Lifetime access • available offline"
    access.storeProblem || access.trialStatus == TrialStatus.UNAVAILABLE -> "Access needs recovery • library preserved"
    access.trialStatus == TrialStatus.NOT_STARTED -> "30-day free trial not started"
    access.trialStatus == TrialStatus.ACTIVE -> "${access.remainingTrialDays} ${if (access.remainingTrialDays == 1) "day" else "days"} left in your free trial"
    else -> "Free trial ended • library and exports preserved"
}

@Composable
fun LifetimeSettingsStatus(onClick: () -> Unit, viewModel: LifetimePurchaseViewModel = hiltViewModel()) {
    val access by viewModel.access.collectAsStateWithLifecycle()
    SettingsGroupHeader("App access")
    SettingsCard {
        TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(8.dp)) {
                Text("Lifetime access & free trial", style = MaterialTheme.typography.titleMedium)
                Text(lifetimeStatus(access), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun LifetimePurchaseScreen(onNavigateBack: () -> Unit, viewModel: LifetimePurchaseViewModel = hiltViewModel()) {
    val access by viewModel.access.collectAsStateWithLifecycle()
    val store by viewModel.store.collectAsStateWithLifecycle()
    val starting by viewModel.starting.collectAsStateWithLifecycle()
    val trialMessage by viewModel.trialMessage.collectAsStateWithLifecycle()
    val activity = LocalContext.current.findActivity()
    LifetimePurchaseContent(
        access = access, store = store, starting = starting, trialMessage = trialMessage,
        canLaunchPurchase = activity != null,
        onStartTrial = viewModel::startTrial,
        onBuy = { activity?.let(viewModel::buy) },
        onRestore = viewModel::restore,
        onRetry = viewModel::retry,
        onNavigateBack = onNavigateBack,
    )
}

@Composable
internal fun LifetimePurchaseContent(
    access: EntitlementState,
    store: BillingUiState,
    starting: Boolean = false,
    trialMessage: String? = null,
    canLaunchPurchase: Boolean = true,
    onStartTrial: () -> Unit,
    onBuy: () -> Unit,
    onRestore: () -> Unit,
    onRetry: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val purchaseBusy = store.status == BillingStatus.PURCHASING || store.status == BillingStatus.PENDING
    SettingsScaffold(title = "Lifetime access", onNavigateBack = onNavigateBack) {
        Text(lifetimeStatus(access), style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Spacer(Modifier.height(16.dp))
        Text("Read and listen with Forge & Fable for a one-time payment. No subscription and no automatic charge after your trial.")
        Spacer(Modifier.height(8.dp))
        Text("Books and external provider subscriptions aren't included.")
        Spacer(Modifier.height(16.dp))
        if (access.loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            if (!access.lifetimeOwned && access.trialStatus == TrialStatus.NOT_STARTED && !access.storeProblem) {
                Text("Your trial lasts exactly 30 days from the moment you tap Start free trial. You can buy lifetime access at any time.")
                Button(onClick = onStartTrial, enabled = !starting, modifier = Modifier.fillMaxWidth()) {
                    Text(if (starting) "Starting…" else "Start free trial • 30 days")
                }
            }
            if (!access.lifetimeOwned) {
                Text(store.localizedPrice?.let { "Lifetime access: $it, paid once" } ?: "Price unavailable from Google Play")
                Button(
                    onClick = onBuy,
                    enabled = canLaunchPurchase && !purchaseBusy && store.localizedPrice != null &&
                        store.status in setOf(BillingStatus.READY, BillingStatus.CANCELLED),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (purchaseBusy) "Purchase in progress" else store.localizedPrice?.let { "Buy lifetime • $it" } ?: "Purchase unavailable") }
            }
        }
        store.message?.let {
            Text(it, modifier = Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
        trialMessage?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (access.pendingAcknowledgementCount > 0) {
            Text("Purchase confirmation is still pending. Connect and retry soon so Google Play can finish processing it.")
        }
        OutlinedButton(onClick = onRestore, enabled = !starting,
            modifier = Modifier.fillMaxWidth()) { Text(if (store.status == BillingStatus.PURCHASING) "Check purchase status" else "Restore purchases") }
        Text("Use the Google Play account that made the purchase. A missing result can mean a different account; reconnect and retry. Confirmed lifetime access works offline.")
        if (access.storeProblem || store.status in setOf(BillingStatus.ERROR, BillingStatus.UNAVAILABLE)) {
            OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Retry access recovery") }
        }
        Spacer(Modifier.height(16.dp))
        Text("When the trial ends, new reading and listening sessions require lifetime access. Your current session can finish. Your books, progress, library management, downloads, backups and exports stay available.")
        TextButton(onClick = onNavigateBack, modifier = Modifier.fillMaxWidth()) { Text("Back to my library") }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
