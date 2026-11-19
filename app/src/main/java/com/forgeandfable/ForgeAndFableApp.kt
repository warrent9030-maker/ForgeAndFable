package com.forgeandfable

import android.app.Application
import androidx.annotation.Keep
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.forgeandfable.data.backup.AutoBackupPolicy
import com.forgeandfable.data.backup.AutoBackupUseCase
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.localimport.LocalFileImporter
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.download.DebridDownloadRecoveryPolicy
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.download.FinishedDownloadCleaner
import com.forgeandfable.data.download.DownloadAttemptPolicy
import com.forgeandfable.domain.download.DownloadNotificationManager
import com.forgeandfable.domain.sync.SyncWorker
import com.forgeandfable.domain.player.PlaybackProgressTracker
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.UpNextController
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class ForgeAndFableApp : Application(), Configuration.Provider, ImageLoaderFactory {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var downloadNotificationManager: DownloadNotificationManager

    // Lazy: only the background recovery below uses these. Building them in
    // onCreate cost about 2s of main thread on a cold start (OkHttp, Room).
    @Inject
    lateinit var appStorageDownloader: dagger.Lazy<AppStorageDownloader>

    @Inject
    lateinit var localFileImporter: dagger.Lazy<LocalFileImporter>

    @Inject
    lateinit var userSettingsDao: dagger.Lazy<UserSettingsDao>

    @Inject
    lateinit var scraperConfigRepository: dagger.Lazy<ScraperConfigRepository>

    @Inject
    lateinit var libraryRepository: dagger.Lazy<LibraryRepository>

    @Inject
    lateinit var autoBackup: dagger.Lazy<AutoBackupUseCase>

    @Inject
    lateinit var finishedDownloadCleaner: dagger.Lazy<FinishedDownloadCleaner>

    @Inject
    lateinit var playbackProgressTracker: PlaybackProgressTracker

    @Inject
    lateinit var playerManager: ForgePlayerManager

    @Inject
    lateinit var upNextController: dagger.Lazy<UpNextController>

    @Inject
    lateinit var nowPlayingWidgetUpdater: dagger.Lazy<com.forgeandfable.ui.widget.NowPlayingWidgetUpdater>

    @Inject
    lateinit var audiobookPlaybackCoordinator: com.forgeandfable.domain.player.AudiobookPlaybackCoordinator

    private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        playbackProgressTracker.start()
        audiobookPlaybackCoordinator.initialize()
        playerManager.restorePersistedPlayback()
        // On the main thread: it drives the player when a book ends.
        upNextController.get().start(mainScope)
        // Keeps the home-screen widget in step with the player; redraws only when what it shows changes.
        nowPlayingWidgetUpdater.get().start(mainScope)
        downloadNotificationManager.createChannels()
        recoveryScope.launch {
            finishedDownloadCleaner.get().start(recoveryScope)
        }
        recoveryScope.launch {
            userSettingsDao.get().observe().collect { settings ->
                com.forgeandfable.domain.download.DownloadActivityStore.allowMobileData.value = settings?.allowMobileDataDownloads == true
            }
        }
        recoveryScope.launch {
            // Android's automatic backup copies app files while the app is closed, so
            // the snapshot it carries has to be current before that: refresh it on
            // start and on every library change, with AutoBackupPolicy deciding which
            // of those turn into a write. A failed write keeps the previous snapshot.
            libraryRepository.get().observeAll().collect { autoBackup.get().refresh() }
        }
        recoveryScope.launch {
            // The observer above only fires again when something changes, so a book
            // added moments after a write would wait for a mutation that a user who
            // puts the app down never makes. This lands the snapshot at the interval
            // boundary, before Android's next backup.
            while (true) {
                delay(AutoBackupPolicy.REFRESH_INTERVAL_MS)
                autoBackup.get().refresh(force = true)
            }
        }
        recoveryScope.launch {
            // Move any legacy inline scraper credentials into encrypted storage before
            // scheduled sync can read the definitions. Failures are represented on the
            // provider row; no credential value is logged or retained in Room.
            scraperConfigRepository.get().migrateLegacyCredentials()
            recoverInterruptedTransfers()
            // Schedule scraper sync only after legacy credentials have been migrated or marked
            // as requiring re-entry, so a worker cannot race the persistence boundary.
            SyncWorker.schedule(this@ForgeAndFableApp)
        }
    }

    /**
     * A foreground transfer can be interrupted without running coroutine cleanup when
     * Android kills the process. On every cold start, remove hidden partial files and
     * enqueue the durable worker so QUEUED/WAITING/READY/DOWNLOADING rows resume.
     * User-paused rows stay PAUSED until an explicit resume, and READY audiobooks are
     * excluded by [DebridDownloadRecoveryPolicy] because they are streamable via debrid.
     * Meant to run once per cold start from [onCreate].
     */
    internal suspend fun recoverInterruptedTransfers() {
        appStorageDownloader.get().cleanUpIncompleteDownloads()
        localFileImporter.get().cleanUpIncompleteImports()
        val allowMobileData = userSettingsDao.get().get()?.allowMobileDataDownloads == true
        // Only when there is a row to resume. An empty run still started a
        // foreground service, and its job arrived while the main thread was
        // busy starting up, which Android reported as "isn't responding".
        val library = libraryRepository.get()
        if (DebridDownloadRecoveryPolicy.hasBatchWork(
                pending = library.getPendingDebridDownloads(),
                retryable = library.getRetryableFailedDownloads(DownloadAttemptPolicy.MAX_AUTO_RETRY_ATTEMPTS),
            )
        ) {
            DebridDownloadRetryWorker.enqueue(this, allowMobileData)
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
