package com.forgeandfable.di

import android.content.Context
import androidx.room.Room
import com.forgeandfable.BuildConfig
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.dao.BookmarkDao
import com.forgeandfable.data.local.dao.ChapterDao
import com.forgeandfable.data.local.dao.CollectionDao
import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.ListeningSessionDao
import com.forgeandfable.data.local.dao.ListeningPositionHistoryDao
import com.forgeandfable.data.local.dao.PlaybackSpeedOverrideDao
import com.forgeandfable.data.local.dao.ProgressDao
import com.forgeandfable.data.local.dao.ScraperConfigDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.remote.AudibleApi
import com.forgeandfable.data.remote.GoogleBooksApi
import com.forgeandfable.data.remote.OpenLibraryApi
import com.forgeandfable.data.remote.RealDebridApi
import com.forgeandfable.data.remote.SafeHttpLogger
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.DebridTokenProvider
import com.forgeandfable.data.remote.auth.EncryptedTokenProvider
import com.forgeandfable.data.remote.auth.EncryptedScraperSecretStore
import com.forgeandfable.data.remote.auth.TokenInterceptor
import com.forgeandfable.data.remote.auth.TokenProvider
import okhttp3.MediaType.Companion.toMediaType
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.ChapterRepository
import com.forgeandfable.data.repository.GoogleBooksRepository
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.OpenLibraryRepository
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlaybackControl
import com.forgeandfable.domain.epub.EpubLibParser
import com.forgeandfable.domain.epub.EpubParser
import com.forgeandfable.domain.mobi.Mobi6Parser
import com.forgeandfable.domain.mobi.MobiParser
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.domain.scraper.PublicOnlyDns
import com.forgeandfable.domain.scraper.ScraperSecretStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.serialization.json.Json

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PublicApiClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class TorBoxApiClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class RealDebridApiClient

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // ── Database ─────────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.NAME,
        )
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15,
                AppDatabase.MIGRATION_15_16,
                AppDatabase.MIGRATION_16_17,
                AppDatabase.MIGRATION_17_18,
                AppDatabase.MIGRATION_18_19,
                AppDatabase.MIGRATION_19_20,
                AppDatabase.MIGRATION_20_21,
                AppDatabase.MIGRATION_21_22,
                AppDatabase.MIGRATION_22_23,
                AppDatabase.MIGRATION_23_24,
                AppDatabase.MIGRATION_24_25,
                AppDatabase.MIGRATION_25_26,
                AppDatabase.MIGRATION_26_27,
                AppDatabase.MIGRATION_27_28,
                AppDatabase.MIGRATION_28_29,
                AppDatabase.MIGRATION_29_30,
            )
            .build()
    }

    @Provides fun provideLibraryItemDao(db: AppDatabase): LibraryItemDao = db.libraryItemDao()
    @Provides fun provideScraperConfigDao(db: AppDatabase): ScraperConfigDao = db.scraperConfigDao()
    @Provides fun provideProgressDao(db: AppDatabase): ProgressDao = db.progressDao()
    @Provides fun provideUserSettingsDao(db: AppDatabase): UserSettingsDao = db.userSettingsDao()
    @Provides fun providePlaybackSpeedOverrideDao(db: AppDatabase): PlaybackSpeedOverrideDao =
        db.playbackSpeedOverrideDao()
    @Provides fun provideCollectionDao(db: AppDatabase): CollectionDao = db.collectionDao()
    @Provides fun provideBookmarkDao(db: AppDatabase): BookmarkDao = db.bookmarkDao()
    @Provides fun provideChapterDao(db: AppDatabase): ChapterDao = db.chapterDao()
    @Provides fun provideBulkExportJobDao(db: AppDatabase): com.forgeandfable.data.local.dao.BulkExportJobDao = db.bulkExportJobDao()

    @Provides fun provideListeningSessionDao(db: AppDatabase): ListeningSessionDao = db.listeningSessionDao()
    @Provides fun provideListeningPositionHistoryDao(db: AppDatabase): ListeningPositionHistoryDao =
        db.listeningPositionHistoryDao()

    // ── Auth / Token ─────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideTokenProvider(@ApplicationContext context: Context): TokenProvider =
        EncryptedTokenProvider(context)

    @Provides
    @Singleton
    fun provideScraperSecretStore(@ApplicationContext context: Context): ScraperSecretStore =
        EncryptedScraperSecretStore(context)

    @Provides
    @Singleton
    fun provideDebridTokenProvider(tokenProvider: TokenProvider): DebridTokenProvider = tokenProvider

    // ── OkHttp ───────────────────────────────────────────────────

    @Provides
    @Singleton
    @TorBoxApiClient
    fun provideOkHttpClient(tokenProvider: TokenProvider): OkHttpClient {
        val logging = HttpLoggingInterceptor(SafeHttpLogger(HttpLoggingInterceptor.Logger.DEFAULT::log)).apply {
            level = if (BuildConfig.DEBUG) {
                redactHeader("Authorization")
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        return OkHttpClient.Builder()
            .addInterceptor(TokenInterceptor(tokenProvider))
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    @RealDebridApiClient
    fun provideRealDebridOkHttpClient(debridTokenProvider: DebridTokenProvider): OkHttpClient {
        val logging = HttpLoggingInterceptor(SafeHttpLogger(HttpLoggingInterceptor.Logger.DEFAULT::log)).apply {
            level = if (BuildConfig.DEBUG) {
                redactHeader("Authorization")
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        return OkHttpClient.Builder()
            .addInterceptor(TokenInterceptor(debridTokenProvider, DebridProviderKey.REAL_DEBRID))
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    @PublicApiClient
    fun providePublicOkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor(SafeHttpLogger(HttpLoggingInterceptor.Logger.DEFAULT::log)).apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        return OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    // ── TorBox API (Retrofit) ────────────────────────────────────

    @Provides
    @Singleton
    fun provideTorBoxApi(@TorBoxApiClient okHttpClient: OkHttpClient): TorBoxApi {
        val json = Json { ignoreUnknownKeys = true }
        return Retrofit.Builder()
            .baseUrl("https://api.torbox.app/v1/api/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(TorBoxApi::class.java)
    }

    @Provides
    @Singleton
    fun provideRealDebridApi(@RealDebridApiClient okHttpClient: OkHttpClient): RealDebridApi {
        val json = Json { ignoreUnknownKeys = true }
        return Retrofit.Builder()
            .baseUrl("https://api.real-debrid.com/rest/1.0/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(RealDebridApi::class.java)
    }

    // ── Repositories ─────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideLibraryRepository(
        libraryItemDao: LibraryItemDao,
        progressDao: ProgressDao,
        collectionDao: CollectionDao,
        bookmarkDao: BookmarkDao,
        listeningPositionHistoryDao: ListeningPositionHistoryDao,
        chapterDao: ChapterDao,
    ): LibraryRepository = LibraryRepository(
        libraryItemDao,
        progressDao,
        collectionDao,
        bookmarkDao,
        listeningPositionHistoryDao,
        chapterDao,
    )

    @Provides
    @Singleton
    fun provideChapterRepository(chapterDao: ChapterDao): ChapterRepository =
        ChapterRepository(chapterDao)

    @Provides
    @Singleton
    fun providePlaybackControl(playerManager: ForgePlayerManager): PlaybackControl = playerManager

    @Provides
    @Singleton
    fun provideScraperConfigRepository(
        scraperConfigDao: ScraperConfigDao,
        secretStore: ScraperSecretStore,
    ): ScraperConfigRepository = ScraperConfigRepository(scraperConfigDao, secretStore)

    @Provides
    @Singleton
    fun provideTorBoxRepository(torBoxApi: TorBoxApi): TorBoxRepository =
        TorBoxRepository(torBoxApi)

    @Provides
    @Singleton
    fun provideRealDebridRepository(realDebridApi: RealDebridApi): RealDebridRepository =
        RealDebridRepository(realDebridApi)

    @Provides
    @Singleton
    fun provideBulkExportRepository(
        bulkExportJobDao: com.forgeandfable.data.local.dao.BulkExportJobDao,
        @ApplicationContext context: Context,
    ): com.forgeandfable.data.repository.BulkExportRepository =
        com.forgeandfable.data.repository.BulkExportRepository(bulkExportJobDao, context)

    @Provides
    @Singleton
    fun provideAppStorageDownloader(
        @ApplicationContext context: Context,
        @PublicApiClient publicOkHttpClient: OkHttpClient,
    ): AppStorageDownloader = AppStorageDownloader(context, publicOkHttpClient)

    @Provides
    @Singleton
    fun provideScraperEngine(
        @PublicApiClient publicOkHttpClient: OkHttpClient,
        secretStore: ScraperSecretStore,
    ): ScraperEngine =
        ScraperEngine(
            publicOkHttpClient.newBuilder()
                .dns(PublicOnlyDns())
                .followRedirects(false)
                .followSslRedirects(false)
                .build(),
            secretStore = secretStore,
        )

    @Provides
    @Singleton
    fun provideEpubParser(parser: EpubLibParser): EpubParser = parser

    @Provides
    @Singleton
    fun provideMobiParser(parser: Mobi6Parser): MobiParser = parser

    // ── Audible API ───────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideAudibleApi(@PublicApiClient okHttpClient: OkHttpClient): AudibleApi =
        AudibleApi(okHttpClient)

    @Provides
    @Singleton
    fun provideAudibleRepository(audibleApi: AudibleApi): AudibleRepository =
        AudibleRepository(audibleApi)

    // ── OpenLibrary API ───────────────────────────────────────────

    @Provides
    @Singleton
    fun provideOpenLibraryApi(@PublicApiClient okHttpClient: OkHttpClient): OpenLibraryApi =
        OpenLibraryApi(okHttpClient)

    @Provides
    @Singleton
    fun provideOpenLibraryRepository(openLibraryApi: OpenLibraryApi): OpenLibraryRepository =
        OpenLibraryRepository(openLibraryApi)

    // ── Google Books API ─────────────────────────────────────────

    @Provides
    @Singleton
    fun provideGoogleBooksApi(@PublicApiClient okHttpClient: OkHttpClient): GoogleBooksApi =
        GoogleBooksApi(okHttpClient)

    @Provides
    @Singleton
    fun provideGoogleBooksRepository(googleBooksApi: GoogleBooksApi): GoogleBooksRepository =
        GoogleBooksRepository(googleBooksApi)

    @Provides
    @Singleton
    fun provideBulkExportJobQueue(
        repo: com.forgeandfable.data.repository.BulkExportRepository
    ): com.forgeandfable.domain.export.BulkExportJobQueue = repo

    @Provides
    @Singleton
    fun provideExportStatusPoller(
        repo: com.forgeandfable.data.repository.BulkExportRepository
    ): com.forgeandfable.domain.export.ExportStatusPoller =
        com.forgeandfable.domain.export.ExportStatusPoller(repo)

    @Provides
    @Singleton
    fun provideTorBoxAudioGateway(torBoxRepository: TorBoxRepository): com.forgeandfable.domain.player.TorBoxAudioGateway =
        com.forgeandfable.domain.player.RepositoryTorBoxAudioGateway(torBoxRepository)

    @Provides
    @Singleton
    fun provideRealDebridAudioGateway(realDebridRepository: RealDebridRepository): com.forgeandfable.domain.player.RealDebridAudioGateway =
        com.forgeandfable.domain.player.RepositoryRealDebridAudioGateway(realDebridRepository)

    @Provides
    @Singleton
    fun provideAudiobookStreamResolver(
        tokenProvider: TokenProvider,
        torBoxGateway: com.forgeandfable.domain.player.TorBoxAudioGateway,
        realDebridGateway: com.forgeandfable.domain.player.RealDebridAudioGateway,
    ): com.forgeandfable.domain.player.AudiobookStreamResolver =
        com.forgeandfable.domain.player.DefaultAudiobookStreamResolver(
            tokenProvider,
            torBoxGateway,
            realDebridGateway,
        )

    @Provides
    @Singleton
    fun provideAudiobookPlaybackCoordinator(
        streamResolver: com.forgeandfable.domain.player.AudiobookStreamResolver,
        userSettingsDao: UserSettingsDao,
        libraryRepository: LibraryRepository,
        playerManager: com.forgeandfable.domain.player.ForgePlayerManager,
    ): com.forgeandfable.domain.player.AudiobookPlaybackCoordinator =
        com.forgeandfable.domain.player.AudiobookPlaybackCoordinator(
            streamResolver,
            userSettingsDao,
            libraryRepository,
            playerManager,
        )

    // ── Shared state ─────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideSelectedItemHolder(): SelectedItemHolder =
        SelectedItemHolder()
}

// toMediaType() is provided by OkHttp 4.x as a String extension — no helper needed.
