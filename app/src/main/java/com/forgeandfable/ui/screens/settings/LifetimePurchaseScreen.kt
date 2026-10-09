package com.forgeandfable.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.forgeandfable.R
import com.forgeandfable.data.billing.BillingUiState
import com.forgeandfable.data.billing.BillingStatus
import com.forgeandfable.data.billing.PlayBillingGateway
import com.forgeandfable.data.billing.EntitlementRepository
import com.forgeandfable.domain.billing.EntitlementState
import com.forgeandfable.domain.billing.TrialStartResult
import com.forgeandfable.domain.billing.TrialStatus
import com.forgeandfable.ui.theme.SurfaceContainerLow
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
    val canStartTrial = !access.loading && !access.lifetimeOwned &&
        access.trialStatus == TrialStatus.NOT_STARTED && !access.storeProblem
    val canBuy = canLaunchPurchase && !purchaseBusy && store.localizedPrice != null &&
        store.status in setOf(BillingStatus.READY, BillingStatus.CANCELLED)
    SettingsScaffold(title = "Lifetime access", onNavigateBack = onNavigateBack) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Display the existing app emblem, cropped inside its circular badge. The
                // launcher bitmap has a baked-in outer background, not an alpha channel.
                Box(Modifier.size(72.dp).clip(CircleShape)) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier.matchParentSize().graphicsLayer {
                            scaleX = 1.65f
                            scaleY = 1.65f
                        },
                    )
                }
                Text("Forge & Fable", style = MaterialTheme.typography.headlineSmall)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Read. Listen.\nMake it yours.",
                    style = MaterialTheme.typography.headlineLarge.copy(lineHeight = 38.sp),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    if (canStartTrial) "Try Forge & Fable for 30 days." else "Your stories. Your library. Your way.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (canStartTrial) {
                BillingAccessCard(highlighted = true) {
                    Text(
                        "START HERE", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.sp),
                    )
                    Text("30-day free trial", style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() })
                    Text("Your trial begins when you tap below and lasts exactly 30 days.",
                        style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = onStartTrial,
                        enabled = !starting,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(if (starting) "Starting…" else "Start free trial", textAlign = TextAlign.Center)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text("No automatic charge when your trial ends.", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(lifetimeStatus(access), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            } else {
                BillingAccessCard(highlighted = access.lifetimeOwned) {
                    Text(lifetimeStatus(access), style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite; heading() })
                    if (access.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (access.lifetimeOwned) {
                        Text("You're all set to read and listen. Thank you for supporting Forge & Fable.",
                            style = MaterialTheme.typography.bodySmall)
                    } else if (access.trialStatus == TrialStatus.ACTIVE && !access.storeProblem) {
                        Text("No automatic charge when your trial ends. Buy lifetime access whenever you're ready.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            trialMessage?.let { BillingNotice(it) }
            if (!access.loading && !access.lifetimeOwned) {
                BillingAccessCard {
                    Text("Lifetime access", style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() })
                    Text("A one-time purchase. No app subscription. Buy whenever you're ready.",
                        style = MaterialTheme.typography.bodySmall)
                    Text(
                        store.localizedPrice?.let { "Lifetime access: $it, paid once" }
                            ?: "Price unavailable from Google Play",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedButton(
                        onClick = onBuy,
                        enabled = canBuy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (canBuy)
                            MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(if (purchaseBusy) "Purchase in progress" else store.localizedPrice?.let { "Buy lifetime • $it" }
                            ?: "Purchase unavailable", textAlign = TextAlign.Center)
                    }
                }
            }
            store.message?.let { BillingNotice(it) }
            if (access.pendingAcknowledgementCount > 0) {
                BillingNotice("Purchase confirmation is still pending. Connect and retry soon so Google Play can finish processing it.")
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRestore, enabled = !starting,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (store.status == BillingStatus.PURCHASING) "Check purchase status" else "Restore purchases",
                        textAlign = TextAlign.Center)
                }
                Text("Use the Google Play account that made the purchase. A missing result can mean a different account; reconnect and retry. Confirmed lifetime access works offline.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (access.storeProblem || store.status in setOf(BillingStatus.ERROR, BillingStatus.UNAVAILABLE)) {
                    OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Retry access recovery", textAlign = TextAlign.Center)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Books and external provider subscriptions aren't included.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("When the trial ends, new reading and listening sessions require lifetime access. Your current session can finish. Your books, progress, library management, downloads, backups and exports stay available.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onNavigateBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Back to my library", textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun BillingAccessCard(highlighted: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = SurfaceContainerLow),
        border = BorderStroke(1.dp, if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun BillingNotice(message: String) {
    Text(message, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
