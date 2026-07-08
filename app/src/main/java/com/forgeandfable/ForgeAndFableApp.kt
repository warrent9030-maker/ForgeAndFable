package com.forgeandfable

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.forgeandfable.domain.download.DownloadNotificationManager
import com.forgeandfable.domain.sync.SyncWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ForgeAndFableApp : Application(), Configuration.Provider, ImageLoaderFactory {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var downloadNotificationManager: DownloadNotificationManager

    override fun onCreate() {
        super.onCreate()
        downloadNotificationManager.createChannels()
        SyncWorker.schedule(this)
    }

    // Audit fix L2: global Coil ImageLoader that rejects cleartext
    // http:// cover URLs. The Android 9+ default blocks cleartext at the
    // platform level, but defense in depth — a future network-security
    // config allowing cleartext would otherwise MITM-expose every cover.
    // Two layers of enforcement: (1) the Coil interceptor catches
    // scheme-in-data; (2) the OkHttp client throws on scheme-in-URL.
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(nonHttpsOkHttpClient())
            .components {
                add(NonHttpsUrlFilterInterceptor())
            }
            .build()

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
