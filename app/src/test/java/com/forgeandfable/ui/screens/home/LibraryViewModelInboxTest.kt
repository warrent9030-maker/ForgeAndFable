package com.forgeandfable.ui.screens.home

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.remote.RealDebridApi
import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.remote.model.RealDebridTorrent
import com.forgeandfable.data.remote.model.TorBoxMyListResponse
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlaybackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelInboxTest {
    private val main = StandardTestDispatcher()
    private val tokens = FakeTokenProvider()
    private val settings = MutableStateFlow(UserSettingsEntity())
    private lateinit var viewModel: LibraryViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(main)
    }

    @After
    fun tearDown() {
        if (::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun savingAndClearingCredentialsUpdatesInboxWithoutChangingSettings() = runTest(main) {
        createViewModel { TorBoxMyListResponse(success = false, detail = "Rejected test key") }
        runCurrent()
        assertFalse(viewModel.uiState.value.torBoxInboxEnabled)

        tokens.saveToken("test-token")
        runCurrent()
        assertTrue(viewModel.uiState.value.torBoxInboxEnabled)
        assertNotNull(viewModel.uiState.value.torBoxInboxError)

        tokens.saveToken(DebridProviderKey.REAL_DEBRID, "test-token")
        runCurrent()
        tokens.clearToken(DebridProviderKey.TORBOX)
        runCurrent()
        assertTrue(viewModel.uiState.value.torBoxInboxEnabled)

        tokens.clearToken(DebridProviderKey.REAL_DEBRID)
        runCurrent()
        val cleared = viewModel.uiState.value
        assertFalse(cleared.torBoxInboxEnabled)
        assertFalse(cleared.torBoxInboxLoading)
        assertTrue(cleared.torBoxInboxItems.isEmpty())
        assertNull(cleared.torBoxInboxError)
    }

    @Test
    fun secondCredentialEmissionCancelsInFlightFetch() = runTest(main) {
        var calls = 0
        var firstFetchCancelled = false
        createViewModel {
            if (++calls == 1) {
                try {
                    awaitCancellation()
                } finally {
                    firstFetchCancelled = true
                }
            }
            TorBoxMyListResponse(success = false, detail = "Second fetch result")
        }
        runCurrent()

        tokens.saveToken("first-token")
        runCurrent()
        assertEquals(1, calls)
        assertTrue(viewModel.uiState.value.torBoxInboxLoading)

        tokens.saveToken("replacement-token")
        runCurrent()
        assertEquals(2, calls)
        assertTrue(firstFetchCancelled)
        assertFalse(viewModel.uiState.value.torBoxInboxLoading)
        assertTrue(viewModel.uiState.value.torBoxInboxError.orEmpty().contains("Second fetch result"))
    }

    @Test
    fun onlyProviderSelectionChangesReloadInboxFromSettings() = runTest(main) {
        var calls = 0
        createViewModel {
            calls++
            TorBoxMyListResponse(success = false)
        }
        tokens.saveToken("test-token")
        runCurrent()
        assertEquals(1, calls)

        val newEmail = "reader@kindle.com"
        settings.value = settings.value.copy(kindleEmail = newEmail, playbackSpeed = 1.5f)
        runCurrent()
        assertEquals(newEmail, viewModel.uiState.value.kindleEmail)
        assertEquals(1, calls)

        settings.value = settings.value.copy(torBoxEnabled = true)
        runCurrent()
        assertEquals(2, calls)
    }

    private fun createViewModel(fetchTorBox: suspend () -> TorBoxMyListResponse) {
        val library = mock<LibraryRepository>()
        `when`(library.observeAll()).thenReturn(emptyFlow())
        `when`(library.observeAllCollections()).thenReturn(emptyFlow())
        `when`(library.observeCollectionItemRefs()).thenReturn(emptyFlow())
        val settingsDao = mock<UserSettingsDao>()
        `when`(settingsDao.observe()).thenReturn(settings)
        val player = mock<ForgePlayerManager>()
        `when`(player.playbackState).thenReturn(MutableStateFlow(PlaybackState()))
        val context = mock<Context>()
        `when`(context.getSharedPreferences(LibraryFilterPreferences.FILE, Context.MODE_PRIVATE))
            .thenReturn(mock<SharedPreferences>())
        val torBoxApi = object : TorBoxApi by mock<TorBoxApi>() {
            override suspend fun myDownloads(offset: Int, limit: Int, bypassCache: Boolean) = fetchTorBox()
        }
        val realDebridApi = object : RealDebridApi by mock<RealDebridApi>() {
            override suspend fun torrents() = Response.success(emptyList<RealDebridTorrent>())
        }
        viewModel = LibraryViewModel(
            libraryRepository = library,
            audibleRepository = mock(),
            torBoxRepository = TorBoxRepository(torBoxApi),
            realDebridRepository = RealDebridRepository(realDebridApi),
            userSettingsDao = settingsDao,
            tokenProvider = tokens,
            appStorageDownloader = mock(),
            localImportScheduler = mock(),
            bulkExportApi = mock(),
            playerManager = player,
            audiobookPlaybackCoordinator = mock(),
            snackbarController = SnackbarController(),
            downloadQueueController = mock(),
            artworkStore = mock(),
            appContext = context,
        )
    }

    private inline fun <reified T : Any> mock(): T = mock(T::class.java)

    private class FakeTokenProvider : TokenProvider {
        private val credentials = mutableMapOf<DebridProviderKey, String>()
        override val tokenChanges = MutableStateFlow(0L)

        override suspend fun getToken() = getToken(DebridProviderKey.TORBOX)
        override suspend fun saveToken(token: String) = saveToken(DebridProviderKey.TORBOX, token)
        override suspend fun clearToken() = clearToken(DebridProviderKey.TORBOX)
        override suspend fun getToken(provider: DebridProviderKey) = credentials[provider]

        override suspend fun saveToken(provider: DebridProviderKey, token: String) {
            credentials[provider] = token
            tokenChanges.value++
        }

        override suspend fun clearToken(provider: DebridProviderKey) {
            credentials.remove(provider)
            tokenChanges.value++
        }
    }
}
