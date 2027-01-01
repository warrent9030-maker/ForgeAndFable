package com.forgeandfable.ui.screens.discover

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.BookmarkDao
import com.forgeandfable.data.local.dao.ChapterDao
import com.forgeandfable.data.local.dao.CollectionDao
import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.dao.ListeningPositionHistoryDao
import com.forgeandfable.data.local.dao.ProgressDao
import com.forgeandfable.data.local.dao.ScraperConfigDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.download.DebridDownloadLocks
import com.forgeandfable.data.download.DownloadNetworkPolicy
import com.forgeandfable.data.download.DownloadRemover
import com.forgeandfable.data.remote.AudibleApi
import com.forgeandfable.data.remote.GoogleBooksApi
import com.forgeandfable.data.remote.OpenLibraryApi
import com.forgeandfable.data.remote.RealDebridApi
import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.ChapterRepository
import com.forgeandfable.data.repository.GenreRepository
import com.forgeandfable.data.repository.GoogleBooksRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.OpenLibraryRepository
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.storage.ArtworkStore
import com.forgeandfable.domain.download.DownloadNotificationManager
import com.forgeandfable.domain.download.DownloadQueueController
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.player.AudiobookPlaybackCoordinator
import com.forgeandfable.domain.player.AudiobookStreamResolver
import com.forgeandfable.domain.player.AudiobookStreamResult
import com.forgeandfable.domain.player.PlaybackControl
import com.forgeandfable.domain.player.PlaybackState
import com.forgeandfable.domain.player.StreamRefreshDescriptor
import com.forgeandfable.domain.player.UpNextPreferences
import com.forgeandfable.domain.scraper.EmptyScraperSecretStore
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.ui.screens.detail.BookDetailViewModel
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverCatalogueDetailRoutingTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        DebridDownloadLocks.clear()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `reopened catalogue result routes to the sentinel and loads the selected item`() = runTest(dispatcher) {
        val savedBook = libraryItem(id = 1L, title = "Saved Library Book", sourceId = "saved-book")
        val firstResult = libraryItem(id = 0L, title = "Catalogue Result A", sourceId = "catalogue-a")
        val secondResult = libraryItem(id = 0L, title = "Catalogue Result B", sourceId = "catalogue-b")
        val libraryDao = RecordingLibraryItemDao(listOf(savedBook))
        val libraryRepository = newLibraryRepository(libraryDao)
        val holder = SelectedItemHolder()

        val discoverViewModel = newDiscoverViewModel(libraryRepository, holder)
        try {
            advanceUntilIdle()

            discoverViewModel.selectSearchResult(firstResult)
            discoverViewModel.selectSearchResult(secondResult)
            assertEquals(listOf(secondResult, firstResult), discoverViewModel.uiState.value.recentlyViewed)

            discoverViewModel.selectSearchResult(firstResult)

            val routeId = discoverViewModel.uiState.value.selectedItemId
            assertEquals(SelectedItemHolder.CATALOGUE_ITEM_ID, routeId)
            assertEquals(-1L, routeId)
            assertEquals(firstResult, holder.item)

            val detailViewModel = newBookDetailViewModel(libraryRepository, holder)
            try {
                detailViewModel.loadItem(requireNotNull(routeId))
                advanceUntilIdle()

                assertEquals(firstResult, detailViewModel.uiState.value.item)
                assertTrue(detailViewModel.uiState.value.item?.title == "Catalogue Result A")
                assertFalse(detailViewModel.uiState.value.item?.title == savedBook.title)
                assertFalse("Saved library book was looked up by its Room id", 1L in libraryDao.getByIdCalls)
                assertFalse("The sentinel must never be looked up in Room", -1L in libraryDao.getByIdCalls)
                assertTrue(libraryDao.getByIdCalls.isEmpty())
                assertNull(holder.item)
            } finally {
                detailViewModel.viewModelScope.cancel()
            }
        } finally {
            discoverViewModel.viewModelScope.cancel()
        }
    }

    private fun libraryItem(id: Long, title: String, sourceId: String) = LibraryItemEntity(
        id = id,
        title = title,
        author = "Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.AUDIBLE,
        sourceId = sourceId,
    )

    private fun newLibraryRepository(libraryItemDao: LibraryItemDao): LibraryRepository =
        LibraryRepository(
            libraryItemDao = libraryItemDao,
            progressDao = unusedDao(ProgressDao::class.java),
            collectionDao = unusedDao(CollectionDao::class.java),
            bookmarkDao = unusedDao(BookmarkDao::class.java),
            listeningPositionHistoryDao = unusedDao(ListeningPositionHistoryDao::class.java),
            chapterDao = unusedDao(ChapterDao::class.java),
        )

    private fun newDiscoverViewModel(
        libraryRepository: LibraryRepository,
        holder: SelectedItemHolder,
    ): DiscoverViewModel {
        val offlineClient = offlineHttpClient()
        val audibleRepository = AudibleRepository(AudibleApi(offlineClient))
        val openLibraryRepository = OpenLibraryRepository(
            openLibraryApi = OpenLibraryApi(offlineClient),
            rankingDispatcher = Dispatchers.Unconfined,
        )
        return DiscoverViewModel(
            libraryRepository = libraryRepository,
            audibleRepository = audibleRepository,
            openLibraryRepository = openLibraryRepository,
            googleBooksRepository = GoogleBooksRepository(GoogleBooksApi(offlineClient)),
            genreRepository = GenreRepository(openLibraryRepository, audibleRepository),
            selectedItemHolder = holder,
        )
    }

    private fun newBookDetailViewModel(
        libraryRepository: LibraryRepository,
        holder: SelectedItemHolder,
    ): BookDetailViewModel {
        val context: Context = ContextWrapper(null)
        val offlineClient = offlineHttpClient()
        val userSettingsDao = FakeUserSettingsDao()
        val chapterDao = unusedDao(ChapterDao::class.java)
        val chapterRepository = ChapterRepository(chapterDao)
        return BookDetailViewModel(
            libraryRepository = libraryRepository,
            scraperConfigRepository = ScraperConfigRepository(
                scraperConfigDao = FakeScraperConfigDao(),
                secretStore = EmptyScraperSecretStore,
            ),
            scraperEngine = ScraperEngine(offlineClient, allowPrivateHosts = true),
            torBoxRepository = TorBoxRepository(unusedInterface(TorBoxApi::class.java)),
            realDebridRepository = RealDebridRepository(unusedInterface(RealDebridApi::class.java)),
            audibleRepository = AudibleRepository(AudibleApi(offlineClient)),
            tokenProvider = FakeTokenProvider(),
            userSettingsDao = userSettingsDao,
            downloadNetworkPolicy = DownloadNetworkPolicy(context),
            playerManager = FakePlaybackControl(),
            audiobookPlaybackCoordinator = stubPlaybackCoordinator(),
            chapterRepository = chapterRepository,
            selectedItemHolder = holder,
            snackbarController = SnackbarController(),
            artworkStore = ArtworkStore(context),
            downloadQueueController = DownloadQueueController(
                appContext = context,
                libraryRepository = libraryRepository,
                userSettingsDao = userSettingsDao,
                notifications = DownloadNotificationManager(context),
            ),
            downloadRemover = DownloadRemover(context, libraryRepository),
            upNextPreferences = UpNextPreferences(fakeSharedPreferences()),
            appContext = context,
        )
    }

    private fun stubPlaybackCoordinator() = AudiobookPlaybackCoordinator(
        streamResolver = object : AudiobookStreamResolver {
            override suspend fun resolve(source: LibraryItemEntity): AudiobookStreamResult =
                throw UnsupportedOperationException("not used")

            override suspend fun refresh(descriptor: StreamRefreshDescriptor): AudiobookStreamResult =
                throw UnsupportedOperationException("not used")
        },
        settingsReader = { null },
        progressReader = { null },
        playbackStarter = {},
        localPathExists = { false },
        refreshHandlerAttacher = {},
    )

    private fun offlineHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .dispatcher(Dispatcher(DirectExecutorService))
        .addInterceptor { throw IOException("offline in unit test") }
        .build()

    private fun fakeSharedPreferences(): SharedPreferences =
        Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "getBoolean" -> false
                "getLong" -> -1L
                "getInt" -> 0
                "getFloat" -> 0f
                "getString" -> null
                "getStringSet" -> emptySet<String>()
                "contains" -> false
                "toString" -> "FakeSharedPreferences"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                else -> throw UnsupportedOperationException("SharedPreferences.${method.name} is not used")
            }
        } as SharedPreferences

    private fun <T> unusedDao(type: Class<T>): T = unusedInterface(type)

    @Suppress("UNCHECKED_CAST")
    private fun <T> unusedInterface(type: Class<T>): T =
        Proxy.newProxyInstance(
            type.classLoader,
            arrayOf(type),
        ) { proxy, method, args ->
            when (method.name) {
                "toString" -> "Unused ${type.simpleName}"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                else -> throw UnsupportedOperationException("${type.simpleName}.${method.name} is not used")
            }
        } as T

    private object DirectExecutorService : AbstractExecutorService() {
        override fun execute(command: Runnable) = command.run()

        override fun shutdown() = Unit

        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()

        override fun isShutdown(): Boolean = false

        override fun isTerminated(): Boolean = false

        override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = true
    }

    private class FakePlaybackControl : PlaybackControl {
        override val playbackState: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        override fun stop() = Unit
        override fun togglePlayPause() = Unit
        override fun seekBy(offsetMs: Long) = Unit
    }

    private class FakeTokenProvider : TokenProvider {
        override val tokenChanges: Flow<Long> = MutableStateFlow(0L)
        override suspend fun getToken(): String? = null
        override suspend fun saveToken(token: String) = Unit
        override suspend fun clearToken() = Unit
    }

    private class FakeUserSettingsDao : UserSettingsDao {
        override fun observe(): Flow<UserSettingsEntity?> = flowOf(UserSettingsEntity())
        override suspend fun get(): UserSettingsEntity = UserSettingsEntity()
        override suspend fun upsert(settings: UserSettingsEntity) = Unit
    }

    private class FakeScraperConfigDao : ScraperConfigDao {
        override fun observeAll(): Flow<List<ScraperConfigEntity>> = flowOf(emptyList())
        override fun observeActive(): Flow<List<ScraperConfigEntity>> = flowOf(emptyList())
        override suspend fun getById(id: Long): ScraperConfigEntity? = null
        override suspend fun getAllSync(): List<ScraperConfigEntity> = emptyList()
        override suspend fun getByName(name: String): ScraperConfigEntity? = null
        override suspend fun getDefault(): ScraperConfigEntity? = null
        override suspend fun insert(config: ScraperConfigEntity): Long = 0L
        override suspend fun update(config: ScraperConfigEntity) = Unit
        override suspend fun delete(config: ScraperConfigEntity) = Unit
        override suspend fun deleteById(id: Long) = Unit
        override suspend fun clearDefaultFlag() = Unit
        override suspend fun updateStatus(id: Long, status: String, errorMessage: String?) = Unit
    }

    private class RecordingLibraryItemDao(
        private val items: List<LibraryItemEntity>,
    ) : LibraryItemDao {
        val getByIdCalls = mutableListOf<Long>()
        val getBySourceCalls = mutableListOf<Pair<String, String>>()
        private val byId = items.associateBy { it.id }
        private val bySource = items.associateBy { it.source.name to it.sourceId }

        override fun observeAll(): Flow<List<LibraryItemEntity>> = flowOf(items)

        override suspend fun getById(id: Long): LibraryItemEntity? {
            getByIdCalls += id
            return byId[id]
        }

        override fun observeById(id: Long): Flow<LibraryItemEntity?> = flowOf(byId[id])
        override suspend fun getAllSync(): List<LibraryItemEntity> = items
        override suspend fun getPendingDebridDownloads(): List<LibraryItemEntity> = emptyList()
        override suspend fun getPausedDownloads(): List<LibraryItemEntity> = emptyList()
        override suspend fun getRetryableFailedDownloads(maxAttempts: Int): List<LibraryItemEntity> = emptyList()

        override suspend fun getBySource(source: String, sourceId: String): LibraryItemEntity? {
            getBySourceCalls += source to sourceId
            return bySource[source to sourceId]
        }

        override fun search(query: String, limit: Int): Flow<List<LibraryItemEntity>> = flowOf(emptyList())
        override fun observeByType(mediaType: String): Flow<List<LibraryItemEntity>> = flowOf(emptyList())
        override fun observeInProgress(): Flow<List<LibraryItemEntity>> = flowOf(emptyList())
        override fun observeDownloadedItems(): Flow<List<LibraryItemEntity>> = flowOf(emptyList())
        override suspend fun getDownloadedItems(): List<LibraryItemEntity> = emptyList()
        override fun countActiveDownloads(): Flow<Int> = flowOf(0)
        override suspend fun insert(item: LibraryItemEntity): Long = item.id
        override suspend fun insertAll(items: List<LibraryItemEntity>) = Unit
        override suspend fun update(item: LibraryItemEntity) = Unit

        override suspend fun updateMetadata(
            id: Long,
            title: String,
            author: String,
            description: String,
            narrator: String,
            language: String,
            abridged: Boolean?,
            edition: String,
            releaseDate: String?,
            coverUrl: String?,
            seriesName: String,
            seriesNumber: Double?,
        ) = Unit

        override suspend fun delete(item: LibraryItemEntity) = Unit
        override suspend fun deleteById(id: Long) = Unit
        override suspend fun requestDownloadCancellation(itemId: Long): Int = 0
        override suspend fun isDownloadCancellationRequested(itemId: Long): Boolean? = false
        override suspend fun getDownloadStatus(itemId: Long): String? = null
        override suspend fun requestDownloadPause(itemId: Long): Int = 0
        override suspend fun requestDownloadResume(itemId: Long): Int = 0
        override suspend fun clearDownloadCancellation(itemId: Long, status: String, error: String?): Int = 0
        override suspend fun clearDownloadStateForItem(itemId: Long) = Unit
        override suspend fun repairMissingDownloadState(itemId: Long, remoteAudioParts: String?) = Unit
        override suspend fun clearAllDownloadStates() = Unit
        override suspend fun updateAudiobookDeliveryOverride(itemId: Long, value: String?) = Unit
        override suspend fun getEditionGroupPeers(groupId: String, excludeId: Long): List<LibraryItemEntity> = emptyList()
        override fun observeEditionGroupPeers(groupId: String, excludeId: Long): Flow<List<LibraryItemEntity>> =
            flowOf(emptyList())

        override suspend fun countEditionGroup(groupId: String): Int = 0
        override suspend fun updateEditionGroup(itemId: Long, groupId: String?) = Unit
        override suspend fun getEditionLinkCandidates(mediaType: String): List<LibraryItemEntity> = emptyList()
        override suspend fun updateDownloadProgress(itemId: Long, progress: Float) = Unit

        override suspend fun updateTransferState(
            id: Long,
            mediaType: MediaType,
            format: MediaFormat,
            fileSize: Long,
            remoteUrl: String?,
            localFilePath: String?,
            localPartPaths: String?,
            torBoxAudioParts: String?,
            torBoxTorrentId: Int?,
            torBoxFileId: Int?,
            realDebridTorrentId: String?,
            realDebridFileId: Int?,
            downloadStatus: com.forgeandfable.domain.model.DownloadStatus,
            downloadError: String?,
            retryCount: Int,
            downloadCancellationRequested: Boolean,
        ) = Unit

        override suspend fun updateLastOpenedAt(itemId: Long, lastOpenedAt: Long) = Unit
        override suspend fun updateFinishedState(itemId: Long, isFinished: Boolean) = Unit
        override suspend fun getWithProgress(id: Long): LibraryWithProgress? = null
        override fun observeAllWithProgress(): Flow<List<LibraryWithProgress>> = flowOf(emptyList())
        override fun searchWithProgress(
            query: String,
            mediaType: String?,
            includeFinished: Boolean,
            includeUnfinished: Boolean,
            limit: Int,
        ): Flow<List<LibraryWithProgress>> = flowOf(emptyList())
    }
}
