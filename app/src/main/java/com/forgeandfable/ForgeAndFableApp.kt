package com.forgeandfable

import android.app.Application
import androidx.annotation.Keep
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.android.billingclient.api.BillingClient
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.download.TransferIdentityPolicy
import com.forgeandfable.data.localimport.LocalFileImporter
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.download.DownloadNotificationManager
import com.forgeandfable.domain.sync.SyncWorker
import com.forgeandfable.domain.player.PlaybackProgressTracker
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.model.DownloadStatus
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class ForgeAndFableApp : Application(), Configuration.Provider, ImageLoaderFactory {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var downloadNotificationManager: DownloadNotificationManager

    @Inject
    lateinit var appStorageDownloader: AppStorageDownloader

    @Inject
    lateinit var libraryRepository: LibraryRepository

    @Inject
    lateinit var localFileImporter: LocalFileImporter

    @Inject
    lateinit var userSettingsDao: UserSettingsDao

    @Inject
    lateinit var scraperConfigRepository: ScraperConfigRepository

    @Inject
    lateinit var playbackProgressTracker: PlaybackProgressTracker

    @Inject
    lateinit var playerManager: ForgePlayerManager

    @Inject
    lateinit var audiobookPlaybackCoordinator: com.forgeandfable.domain.player.AudiobookPlaybackCoordinator

    /** Present so release minify keeps Play Billing. Not connected and not used to purchase. */
    @field:Keep
    @Inject
    lateinit var billingClient: BillingClient

    @field:Keep
    private var playBillingClientReady: Boolean = false

    private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Record readiness so R8 keeps the client. False until a later milestone connects.
        playBillingClientReady = billingClient.isReady
        playbackProgressTracker.start()
        audiobookPlaybackCoordinator.initialize()
        playerManager.restorePersistedPlayback()
        downloadNotificationManager.createChannels()
        recoveryScope.launch {
            userSettingsDao.observe().collect { settings ->
                com.forgeandfable.domain.download.DownloadActivityStore.allowMobileData.value = settings?.allowMobileDataDownloads == true
            }
        }
        // A foreground transfer can be interrupted without running coroutine cleanup when
        // Android kills the process. On every cold start, retain durable partial files and
        // enqueue the durable worker so QUEUED/WAITING/READY/DOWNLOADING rows resume.
        // User-paused rows stay PAUSED until an explicit resume.
        recoveryScope.launch {
            // Move any legacy inline scraper credentials into encrypted storage before
            // scheduled sync can read the definitions. Failures are represented on the
            // provider row; no credential value is logged or retained in Room.
            scraperConfigRepository.migrateLegacyCredentials()
            val retainedTransfers = libraryRepository.getAllItems()
                .filter { !it.downloadCancellationRequested && it.downloadStatus in setOf(
                    DownloadStatus.PAUSED, DownloadStatus.QUEUED, DownloadStatus.WAITING,
                    DownloadStatus.READY, DownloadStatus.DOWNLOADING, DownloadStatus.FAILED,
                ) }
                .flatMapTo(mutableSetOf()) { TransferIdentityPolicy.forItem(it) }
            appStorageDownloader.cleanUpIncompleteDownloads(retainedTransfers)
            localFileImporter.cleanUpIncompleteImports()
            val allowMobileData = userSettingsDao.get()?.allowMobileDataDownloads == true
            DebridDownloadRetryWorker.enqueue(this@ForgeAndFableApp, allowMobileData)
            // Schedule scraper sync only after legacy credentials have been migrated or marked
            // as requiring re-entry, so a worker cannot race the persistence boundary.
            SyncWorker.schedule(this@ForgeAndFableApp)
        }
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
