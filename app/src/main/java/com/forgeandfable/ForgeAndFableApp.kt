package com.forgeandfable

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.forgeandfable.domain.download.DownloadNotificationManager
import com.forgeandfable.domain.sync.SyncWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ForgeAndFableApp : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var downloadNotificationManager: DownloadNotificationManager

    override fun onCreate() {
        super.onCreate()
        downloadNotificationManager.createChannels()
        SyncWorker.schedule(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
