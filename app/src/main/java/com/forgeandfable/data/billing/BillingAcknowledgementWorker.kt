package com.forgeandfable.data.billing

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.CancellationException

@HiltWorker
class BillingAcknowledgementWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val billing: PlayBillingGateway,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if (billing.processBackgroundAcknowledgements()) Result.success() else Result.retry()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Infrastructure/storage interruptions must not permanently drop acknowledgement work.
        // Deliberately do not log exceptions that could contain purchase material.
        Result.retry()
    }

    companion object {
        suspend fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<BillingAcknowledgementWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInitialDelay(30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("billing-acknowledgement", ExistingWorkPolicy.APPEND_OR_REPLACE, request).result.await()
        }
    }
}
