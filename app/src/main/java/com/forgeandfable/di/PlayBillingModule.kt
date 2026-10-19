package com.forgeandfable.di

import com.forgeandfable.data.billing.AndroidEntitlementStore
import com.forgeandfable.data.billing.AndroidTrialClock
import com.forgeandfable.data.billing.EntitlementStore
import com.forgeandfable.domain.billing.TrialClock
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayBillingModule {
    @Binds @Singleton
    abstract fun entitlementStore(store: AndroidEntitlementStore): EntitlementStore
    @Binds @Singleton
    abstract fun trialClock(clock: AndroidTrialClock): TrialClock
}
