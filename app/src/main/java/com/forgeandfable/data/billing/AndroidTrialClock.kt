package com.forgeandfable.data.billing

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.forgeandfable.domain.billing.ClockReading
import com.forgeandfable.domain.billing.TrialClock
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AndroidTrialClock @Inject constructor(@ApplicationContext private val context: Context) : TrialClock {
    override fun read(): ClockReading = ClockReading(
        utcMillis = System.currentTimeMillis(),
        elapsedRealtimeMillis = SystemClock.elapsedRealtime(),
        bootId = try {
            // BOOT_COUNT, rather than elapsedRealtime growth, positively identifies a boot.
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT).takeIf { it >= 0 }?.let { "boot:$it" }
        } catch (_: Exception) {
            null
        },
    )
}
