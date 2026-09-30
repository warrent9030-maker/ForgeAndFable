package com.forgeandfable.di

import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.PurchasesUpdatedListener
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Builds a Play Billing client so release minify keeps the Billing library,
 * whose manifest merges `com.android.vending.BILLING`.
 *
 * This client is not connected. Product queries, purchase flows, and
 * entitlements belong to a later milestone.
 */
@Module
@InstallIn(SingletonComponent::class)
object PlayBillingModule {
    private val purchasesUpdatedListener = PurchasesUpdatedListener { _, _ -> }

    @Provides
    @Singleton
    fun provideBillingClient(@ApplicationContext context: Context): BillingClient =
        BillingClient.newBuilder(context)
            .setListener(purchasesUpdatedListener)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build(),
            )
            .build()
}
